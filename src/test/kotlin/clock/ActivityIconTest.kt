package clock.probe

import org.junit.Assert.*
import org.junit.Test

class ActivityIconTest {
    @Test fun pairedAndLocalTimersOfferTheSameActivitiesIncludingShower() {
        val paired = linkedTimers.map { it.first }
        assertTrue("Shower" in activities)
        assertEquals(activities.toSet(), paired.toSet())
        assertEquals(paired.size, paired.distinct().size)
    }

    @Test fun showerLabelsHaveTheirOwnIcon() {
        for (name in listOf("Shower", "Shower time", "Take a shower", "Have a shower")) {
            assertEquals(name, "Shower", activityIcon(name).name)
        }
    }

    @Test fun everyPresetHasAnIllustration() {
        for (name in activities + linkedTimers.map { it.first }) {
            assertNotEquals(name, ActivityIcon.Other, activityIcon(name))
        }
    }

    @Test fun calendarAndRoutineNamesChooseTheSamePictures() {
        val examples = mapOf(
            " Leave home " to ActivityIcon.Shoes, "leaving the house" to ActivityIcon.Shoes,
            "Swim lesson" to ActivityIcon.Swim, "SWIMMING" to ActivityIcon.Swim,
            "Bed Time" to ActivityIcon.Bed, "Bedtime" to ActivityIcon.Bed,
            "Story time" to ActivityIcon.Book, "Playtime" to ActivityIcon.Play,
            "School" to ActivityIcon.School, "Bath time" to ActivityIcon.Bath,
            "Dinner" to ActivityIcon.Meal, "Put on shoes" to ActivityIcon.Shoes,
            "Music" to ActivityIcon.Music, "Homework" to ActivityIcon.Homework,
            "Car ride" to ActivityIcon.Car, "Breakfast" to ActivityIcon.Cereal,
            "Teeth" to ActivityIcon.Teeth, "TV time" to ActivityIcon.Television,
            "Get dressed for bed" to ActivityIcon.Dress,
            "Get dressed" to ActivityIcon.Dress, "School fundraiser" to ActivityIcon.Other
        )
        examples.forEach { (name, icon) -> assertEquals(name, icon, activityIcon(name)) }
    }
}
