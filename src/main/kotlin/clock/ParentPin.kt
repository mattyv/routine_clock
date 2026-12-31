package clock.probe

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.Toast
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private const val MAX_FAILURES = 5
private const val COOLDOWN_MS = 30_000L
private const val MIN_DIGITS = 4
private const val MAX_DIGITS = 8

internal data class PinRecord(val verifier: String? = null, val failures: Int = 0, val retryAt: Long = 0)
internal enum class PinResult { INVALID, CONFIRM, MISMATCH, GRANTED, DENIED, LOCKED }

internal class PinGate(initial: PinRecord, changing: Boolean = false) {
    var record = initial
        private set
    val setting = changing || initial.verifier == null
    private var proposed: String? = null

    fun enter(pin: CharArray, now: Long): PinResult = try {
        when {
            now < record.retryAt -> PinResult.LOCKED
            !validPin(pin) -> PinResult.INVALID
            setting -> setPin(pin)
            matches(pin, requireNotNull(record.verifier)) -> grant(requireNotNull(record.verifier))
            else -> failedAttempt(now)
        }
    } finally {
        pin.fill('\u0000')
    }

    private fun setPin(pin: CharArray): PinResult {
        val previous = proposed
        if (previous == null) {
            proposed = newVerifier(pin)
            return PinResult.CONFIRM
        }
        proposed = null
        return if (matches(pin, previous)) grant(previous) else PinResult.MISMATCH
    }

    private fun grant(verifier: String): PinResult {
        record = PinRecord(verifier)
        return PinResult.GRANTED
    }

    private fun failedAttempt(now: Long): PinResult {
        val failures = record.failures + 1
        if (failures >= MAX_FAILURES) {
            record = record.copy(failures = 0, retryAt = now + COOLDOWN_MS)
            return PinResult.LOCKED
        }
        record = record.copy(failures = failures)
        return PinResult.DENIED
    }
}

// PIN format and verifier encoding. A pending PIN never leaves its dialog.
private fun validPin(pin: CharArray) =
    pin.size in MIN_DIGITS..MAX_DIGITS && pin.all { it in '0'..'9' }

private const val SALT_BYTES = 16
private const val HASH_BITS = 256
private const val ITERATIONS = 600_000

private fun newVerifier(pin: CharArray): String {
    val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
    return Base64.getEncoder().encodeToString(salt + derive(pin, salt))
}

private fun matches(pin: CharArray, verifier: String): Boolean {
    val data = Base64.getDecoder().decode(verifier)
    val salt = data.copyOfRange(0, SALT_BYTES)
    val expected = data.copyOfRange(SALT_BYTES, data.size)
    return MessageDigest.isEqual(expected, derive(pin, salt))
}

private fun derive(pin: CharArray, salt: ByteArray): ByteArray {
    val spec = PBEKeySpec(pin, salt, ITERATIONS, HASH_BITS)
    return try {
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally {
        spec.clearPassword()
    }
}

fun requestParentPin(activity: Activity, onVerified: () -> Unit) {
    PinDialog(activity, changing = false, onVerified).show()
}

// Only called from the unlocked parent controls.
fun changeParentPin(activity: Activity) {
    PinDialog(activity, changing = true) {
        Toast.makeText(activity, "PIN changed", Toast.LENGTH_SHORT).show()
    }.show()
}

private class PinDialog(
    private val activity: Activity,
    changing: Boolean,
    private val onVerified: () -> Unit
) : DefaultLifecycleObserver {
    private val owner = activity as LifecycleOwner
    private val preferences = activity.getSharedPreferences("parent-pin", Context.MODE_PRIVATE)
    private val gate = PinGate(preferences.readPin(), changing)
    private val input = pinField(activity)
    private val mint = 0xff77d3bd.toInt()
    private val title = when {
        changing -> "Change parent PIN"
        gate.setting -> "Set parent PIN"
        else -> "Parent PIN"
    }
    private val action = if (gate.setting) "Continue" else "Unlock"
    private val dialog = AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
        .setTitle(title)
        .setMessage("Enter $MIN_DIGITS to $MAX_DIGITS digits")
        .setView(input)
        .setNegativeButton("Cancel", null)
        .setPositiveButton(action, null)
        .create()

    fun show() {
        owner.lifecycle.addObserver(this)
        dialog.setOnDismissListener {
            input.text.clear()
            owner.lifecycle.removeObserver(this)
        }
        dialog.window?.apply {
            addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        }
        input.requestFocus()
        dialog.show()
        confirm.setTextColor(mint)
        confirm.setOnClickListener { submit() }
        input.setOnEditorActionListener { _, _, _ -> submit(); true }
    }

    override fun onStop(owner: LifecycleOwner) = dialog.dismiss()

    private val confirm get() = dialog.getButton(AlertDialog.BUTTON_POSITIVE)

    private fun submit() {
        if (!confirm.isEnabled) return
        confirm.isEnabled = false
        val digits = input.takePin()
        dialog.setMessage("Checking…")
        owner.lifecycleScope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching { gate.enter(digits, System.currentTimeMillis()) }
            }
            if (!dialog.isShowing || activity.isFinishing || activity.isDestroyed) return@launch
            result.onSuccess(::respond).onFailure {
                dialog.setMessage("Unable to check PIN. Close and try again.")
            }
        }
    }

    private fun respond(result: PinResult) {
        confirm.isEnabled = true
        when (result) {
            PinResult.GRANTED -> {
                preferences.storePin(gate.record)
                dialog.dismiss()
                onVerified()
            }
            PinResult.CONFIRM -> {
                dialog.setTitle("Confirm parent PIN")
                dialog.setMessage("Enter the same PIN again")
                confirm.text = "Save"
            }
            PinResult.MISMATCH -> {
                dialog.setTitle(title)
                dialog.setMessage("PINs didn’t match. Start again.")
                confirm.text = action
            }
            PinResult.INVALID -> dialog.setMessage("Use $MIN_DIGITS to $MAX_DIGITS digits")
            PinResult.DENIED -> {
                preferences.storePin(gate.record)
                dialog.setMessage("Incorrect PIN. Try again.")
            }
            PinResult.LOCKED -> {
                preferences.storePin(gate.record)
                val wait = (gate.record.retryAt - System.currentTimeMillis()).coerceAtLeast(0)
                dialog.setMessage("Try again in ${(wait + 999) / 1000} seconds")
            }
        }
    }
}

// Android input and persistence boundary.
private fun pinField(activity: Activity) = EditText(activity).apply {
    inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
    imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    isSaveEnabled = false
    gravity = Gravity.CENTER
    textSize = 32f
    contentDescription = "Parent PIN"
}

private fun EditText.takePin(): CharArray {
    val digits = CharArray(text.length)
    TextUtils.getChars(text, 0, digits.size, digits, 0)
    text.clear()
    return digits
}

private fun SharedPreferences.readPin() = PinRecord(
    getString("verifier", null), getInt("failures", 0), getLong("retryAt", 0)
)

private fun SharedPreferences.storePin(record: PinRecord) {
    edit().putString("verifier", record.verifier)
        .putInt("failures", record.failures)
        .putLong("retryAt", record.retryAt)
        .apply()
}
