package clock.probe

import org.junit.Assert.*
import org.junit.Test

class ActivityIconTest {
    @Test fun storiesUseTheBookIcon() {
        assertEquals(ActivityIcon.Book, activityIcon("Stories"))
        assertEquals(ActivityIcon.Book, activityIcon("Bedtime stories"))
        assertEquals(ActivityIcon.Book, activityIcon("Time for STORIES!"))
    }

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

    @Test fun findTheFirstActivityInACombinedLabel() {
        assertEquals(ActivityIcon.Shoes, activityIcon("leave house and do a dance"))
        assertEquals(ActivityIcon.Shoes, activityIcon("Please LEAVE the house after breakfast"))
        assertEquals(ActivityIcon.Teeth, activityIcon("Morning: brush teeth and get dressed"))
        assertEquals(ActivityIcon.Dress, activityIcon("Now get dressed for bed, brush teeth"))
        assertEquals(ActivityIcon.Television, activityIcon("Watch TV after dinner"))
        assertEquals(ActivityIcon.Bed, activityIcon("Time for bed time"))
        assertEquals(ActivityIcon.Book, activityIcon("Our bedtime story tonight"))
        assertEquals(ActivityIcon.Other, activityIcon("Cartwheel and rehearsal"))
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
            "Brush teeth, wash face" to ActivityIcon.Teeth,
            "Teeth" to ActivityIcon.Teeth, "TV time" to ActivityIcon.Television,
            "Get dressed for bed" to ActivityIcon.Dress,
            "Get dressed" to ActivityIcon.Dress, "School fundraiser" to ActivityIcon.School
        )
        examples.forEach { (name, icon) -> assertEquals(name, icon, activityIcon(name)) }
    }
}
