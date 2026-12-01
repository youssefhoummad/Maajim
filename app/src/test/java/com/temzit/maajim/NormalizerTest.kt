package com.temzit.maajim

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Test

class NormalizerTest {
    @Test fun matchesPythonImplementation() {
        val text = javaClass.getResourceAsStream("/norm_vectors.json")!!.readBytes().toString(Charsets.UTF_8)
        val arr = JSONArray(text)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i); val w = o.getString("in")
            assertEquals("norm $w", o.getString("norm"), Normalizer.norm(w))
            assertEquals("plain $w", o.getString("plain"), Normalizer.plain(w))
            val c = o.getJSONArray("cands"); val want = List(c.length()) { c.getString(it) }
            assertEquals("cands $w", want, Normalizer.rootCandidates(w))
        }
    }
}
