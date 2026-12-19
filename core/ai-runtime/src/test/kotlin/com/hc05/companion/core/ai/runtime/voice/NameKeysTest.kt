package com.hc05.companion.core.ai.runtime.voice

import org.junit.Assert.assertEquals
import org.junit.Test

/** Every name word the seeded households use, as stored, in Hindi and in Telugu. */
private val NAMES = """
    Ramesh रमेश రమేష్
    Yadav यादव యాదవ్
    Suresh सुरेश సురేష్
    Reddy रेड्डी రెడ్డి
    Lakshmi लक्ष्मी లక్ష్మి
    Narayana नारायण నారాయణ
    Venkatesh वेंकटेश వెంకటేష్
    Goud गौड़ గౌడ్
    Imran इमरान ఇమ్రాన్
    Ali अली అలీ
    Maheshwari महेश्वरी మహేశ్వరి
    Bai बाई బాయి
    Prakash प्रकाश ప్రకాష్
    Rao राव రావు
    Narasimha नरसिम्हा నరసింహ
    Chary चारी చారి
    Sunita सुनीता సునీత
    Devi देवी దేవి
    Kavitha कविता కవిత
    Anitha अनीता అనిత
    Swathi स्वाति స్వాతి
    Diya दिया దియా
    Kumari कुमारी కుమారి
    Shankar शंकर శంకర్
    Raju राजू రాజు
    Srinivas श्रीनिवास శ్రీనివాస్
    Kiran किरण కిరణ్
    Mohan मोहन మోహన్
    Naveen नवीन నవీన్
    Satish सतीश సతీష్
    Prasad प्रसाद ప్రసాద్
    Harish हरीश హరీష్
    Gopal गोपाल గోపాల్
    Shiva शिव శివ
    Ravi रवि రవి
    Deepak दीपक దీపక్
    Karthik कार्तिक కార్తిక్
    Vijay विजय విజయ్
    Manoj मनोज మనోజ్
    Ashok अशोक అశోక్
    Sharma शर्मा శర్మ
    Verma वर्मा వర్మ
    Naidu नायडू నాయుడు
    Patel पटेल పటేల్
    Kumar कुमार కుమార్
    Das दास దాస్
    Begum बेगम బేగం
    Babu बाबू బాబు
    Murthy मूर्ति మూర్తి
""".trim().lines().map { it.trim().split(" ") }

class NameKeysTest {

    @Test
    fun eachNameIsFoundInHindiAndTelugu() {
        val missed = NAMES.flatMap { (stored, hindi, telugu) ->
            listOf(hindi, telugu).filterNot { isNamed(it, stored.lowercase()) }
                .map { "$stored ($it): ${nameKey(it)} != ${nameKey(stored)}" }
        }
        assertEquals("", missed.joinToString("\n"))
    }

    @Test
    fun differentNamesNeverMatchEachOther() {
        val clashes = NAMES.flatMap { (stored, _, _) ->
            NAMES.filter { it[0] != stored }.flatMap { other ->
                other.drop(1).filter { isNamed(it, stored.lowercase()) }.map { "$it matches $stored" }
            }
        }
        assertEquals("", clashes.joinToString("\n"))
    }

    @Test
    fun caseEndingsAreAllowedAndCommandWordsAreNotNames() {
        assertEquals(true, isNamed("లక్ష్మికి", "lakshmi"))
        assertEquals(true, isNamed("కవితగారి", "kavitha"))
        val words = listOf("विजिट", "खोलो", "दिखाओ", "విజిట్", "చూపించు", "आज", "కుటుంబం", "बीपी", "తెరవండి", "परिवार")
        val clashes = words.flatMap { word -> NAMES.filter { isNamed(word, it[0].lowercase()) }.map { "$word matches ${it[0]}" } }
        assertEquals("", clashes.joinToString("\n"))
    }
}
