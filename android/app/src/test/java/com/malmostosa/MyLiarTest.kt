package com.malmostosa

import com.malmostosa.core.ExportData
import com.malmostosa.core.Profile
import com.malmostosa.core.Sex
import com.malmostosa.core.Stats
import com.malmostosa.ui.myLiarVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MyLiarTest {
    private fun data(followers: List<String>, following: List<String>) =
        ExportData(null, emptyList(), followers.associateWith { null }, following.associateWith { null }, 0)

    @Test fun share_of_followers_not_followed_back() {
        val me = Stats.myLiar(data(listOf("a", "b", "c", "d"), listOf("a", "x")))!!
        assertEquals(4, me.followers); assertEquals(3, me.notBack); assertEquals("si", me.level)
        assertEquals("poco", Stats.myLiar(data(listOf("a", "b", "c", "d", "e"), listOf("a", "b", "c", "d")))!!.level)
        assertEquals("no", Stats.myLiar(data(listOf("a", "b"), listOf("a", "b")))!!.level)
        assertNull(Stats.myLiar(data(emptyList(), listOf("a"))))
    }

    @Test fun title_and_verdict_follow_my_gender() {
        val girl = Profile(Sex.F, Sex.M)
        assertEquals("E tu sei una mentirosa?", girl.myLiarTitle)
        assertEquals("E tu sei un mentiroso?", Profile.DEFAULT.myLiarTitle)
        assertEquals("Un po' mentirosa: qualche follow lo lasci cadere.", myLiarVerdict("poco", girl))
    }
}
