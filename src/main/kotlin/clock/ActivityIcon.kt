package clock.probe

internal enum class ActivityIcon {
    Dress, Cereal, Teeth, Television, Swim, Bed, Book, Play, School, Shower, Bath, Meal, Shoes, Music, Homework, Car, Other
}

internal fun activityIcon(name: String) = when (name.trim().lowercase()) {
    "get dressed", "get dressed for bed", "dress", "dressing" -> ActivityIcon.Dress
    "breakfast", "cereal" -> ActivityIcon.Cereal
    "brush teeth", "brushing", "teeth", "brush", "toothbrushing" -> ActivityIcon.Teeth
    "leave", "leaving", "leave home", "leaving home", "leave the house", "leaving the house",
    "shoes", "shoes on", "put on shoes", "put shoes on", "trainers" -> ActivityIcon.Shoes
    "swim", "swimming", "swim lesson", "swimming lesson", "swimming lessons", "swim class", "pool" -> ActivityIcon.Swim
    "bed", "bedtime", "bed time", "get ready for bed", "sleep", "nap", "lights out" -> ActivityIcon.Bed
    "read", "reading", "story", "story time", "storytime", "bedtime story", "books" -> ActivityIcon.Book
    "play", "play time", "playtime", "free play", "toys", "blocks" -> ActivityIcon.Play
    "school", "school bag", "schoolbag", "backpack", "pack bag", "pack school bag" -> ActivityIcon.School
    "shower", "shower time", "showertime", "take a shower", "have a shower", "wash" -> ActivityIcon.Shower
    "bath", "bath time", "bathtime" -> ActivityIcon.Bath
    "lunch", "dinner", "supper", "eat", "meal", "snack", "snack time" -> ActivityIcon.Meal
    "music", "music lesson", "piano", "piano practice", "singing" -> ActivityIcon.Music
    "homework", "study", "writing", "drawing", "colouring", "art" -> ActivityIcon.Homework
    "car", "car ride", "drive", "car time", "pick up", "pickup" -> ActivityIcon.Car
    else -> if (isTelevision(name)) ActivityIcon.Television else ActivityIcon.Other
}
