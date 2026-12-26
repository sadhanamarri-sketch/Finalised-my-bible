package com.example.mybible.search

/**
 * Words as they're said and written today, and how the Telugu Bible, in an older Telugu, has them: ప్రేమించండి,
 * ప్రేమించుడి; చెప్పాడు, చెప్పెను; కొత్త, క్రొత్త. For [ClosestWords]; an ordinary search goes by [TeluguSearch.formsOf] only.
 */
internal object TodaysTelugu {

    /** A word as the Bible may have it, by its [sound]; [off] half sounds count against it. [exactly]: only when that's its sound or next to it. */
    class Way(val word: String, val off: Int, val exactly: Boolean) {
        val sound: String = TeluguSounds.of(word)
    }

    /** [word] as it is, and with an ending, or a beginning, the Bible has for its own. The likeliest first by [Way.off], of those the last. */
    fun waysOf(word: String): List<Way> {
        val out = LinkedHashMap<String, Way>()
        for (ended in endedAsInTheBible(word)) out.putIfAbsent(TeluguSounds.of(ended), Way(ended, 0, false))
        for (begun in begunAsInTheBible(word)) for (ended in endedAsInTheBible(begun)) out.putIfAbsent(TeluguSounds.of(ended), Way(ended, 1, true))
        return out.values.toList()
    }

    // Itself first, the likeliest last.
    private fun endedAsInTheBible(word: String): Set<String> {
        val out = LinkedHashSet<String>()
        out += word
        for ((today, old) in ENDINGS) if (word.endsWith(today) && word.length > today.length + 1) out += word.removeSuffix(today) + old
        out += TeluguSearch.formsOf(word)
        for ((today, old) in WITHIN) for (ended in out.toList()) if (today in ended) out += ended.replace(today, old)
        return out
    }

    private val ENDINGS = pairs(
        """
        ం=మ ్=ు ండి=ుడి ాడు=ెను ింది=ెను ారు=ిరి ాను=ితిని ావు=ితివి ున్నాడు=ుండెను ితే=ినయెడల ంటే=న్నయెడల ుడ్ని=ుని ుణ్ణి=ుని
        ుతాడు=ును ుతుంది=ును ుతారు=ుదురు ుతాను=ెదను ుతావు=ెదవు ిస్తే=ించినయెడల ుకో=ుకొనుము ుకోండి=ుకొనుడి ుకుంటే=ుకొనినయెడల
        ిస్తాడు=ించును ిస్తుంది=ించును ిస్తారు=ించుదురు ిస్తాను=ించెదను ిస్తావు=ించెదవు వద్దు=కుము వద్దు=కుడి
        డం=ుట డానికి=ుటకు ుకోవడం=ుకొనుట ుకోవడానికి=ుకొనుటకు ాలి=వలెను ించాలి=ింపవలెను వాళ్ళు=వారు వాళ్ళకు=వారికి వాళ్ళని=వారిని వాళ్ళను=వారిని
        """
    )

    // ప్రేమిస్తున్నాడు, ప్రేమించుచున్నాడు; ప్రేమించేవారు, ప్రేమించువారు; చింతించకండి, చింతింపకుడి.
    private val WITHIN = pairs("వస్తున్న=వచ్చుచున్న ఇస్తున్న=ఇచ్చుచున్న చేస్తున్న=చేయుచున్న ిస్తున్న=ించుచున్న ుతున్న=ుచున్న ించే=ించు ించక=ింపక ించబడ=ింపబడ ించలే=ింపలే")

    // Names begun with జ for the Bible's య (జెరూసలేం, యెరూషలేము); words that had a ర after their first letter (కొత్త, క్రొత్త; కింద,
    // క్రింద), or వ్ర for ర (రాయండి, వ్రాయుడి); and ళ్ల for ండ్ల (పెళ్లి, పెండ్లి; ఇళ్లు, ఇండ్లు).
    private fun begunAsInTheBible(word: String): List<String> = listOfNotNull(
        word.takeIf { it[0] == 'జ' }?.let { "య" + it.drop(1) },
        word.takeIf { it[0] == 'ర' }?.let { "వ్$it" },
        word.takeIf { it[0] in "కగతపబమవద" && it.getOrNull(1) != '్' }?.let { it.take(1) + "్ర" + it.drop(1) },
        word.replace("ళ్ళ", "ళ్ల").takeIf { "ళ్ల" in it }?.replace("ళ్ల", "ండ్ల")
    )

    /**
     * The Bible's word for [word] when its sound wouldn't tell, or would tell another: names as in English (జాన్, యోహాను), and
     * a few everyday words (కళ్లు, eyes, not కాళ్లు, legs). With an ending, "జాన్‌కు", too.
     */
    fun told(word: String): String? {
        val sound = TeluguSounds.of(word)
        val start = (sound.length downTo 2).firstOrNull { sound.take(it) in TOLD && sound.drop(it) in CASES } ?: return null
        return TOLD[sound.take(start)]
    }

    /** Every word [told] can give. */
    internal val toldWords: Collection<String> get() = TOLD.values

    // By their sound without a last ్ or ు: జాన్, జాను.
    private val TOLD: Map<String, String> = pairs(
        """
        యేసయ్య=యేసు జీసస్=యేసు జీజస్=యేసు క్రైస్ట్=క్రీస్తు ఆడమ్=ఆదాము ఈవ్=హవ్వ నోవా=నోవహు నోహ=నోవహు ఐజాక్=ఇస్సాకు జాకబ్=యాకోబు రేచల్=రాహేలు
        జోసెఫ్=యోసేపు జూడా=యూదా జూడాస్=యూదా మోసెస్=మోషే ఆరోన్=అహరోను జాషువా=యెహోషువ గిడియన్=గిద్యోను సాంసన్=సమ్సోను శామ్యూల్=సమూయేలు
        డేవిడ్=దావీదు సాల్మన్=సొలొమోను ఎలిజా=ఏలీయా జాబ్=యోబు జోబ్=యోబు ఐజయా=యెషయా ఎజెకియేల్=యెహెజ్కేలు డేనియల్=దానియేలు మైకా=మీకా జోనా=యోనా
        మేరీ=మరియ మరియమ్మ=మరియ జాన్=యోహాను పీటర్=పేతురు పాల్=పౌలు జేమ్స్=యాకోబు మాథ్యూ=మత్తయి ల్యూక్=లూకా థామస్=తోమా ఆండ్రూ=అంద్రెయ స్టీఫెన్=స్తెఫను
        లాజరస్=లాజరు నికోడెమస్=నీకొదేము బరబ్బాస్=బరబ్బ బర్నబాస్=బర్నబా మైఖేల్=మిఖాయేలు సైతాన్=సాతాను
        ఈజిప్ట్=ఐగుప్తు బాబిలోన్=బబులోను జోర్డాన్=యొర్దాను రోమ్=రోమా గలిలీ=గలిలయ డమాస్కస్=దమస్కు కల్వరి=గొల్గొతా
        కళ్ళు=కన్నులు వాళ్ళు=వారు వాళ్ళకు=వారికి వాళ్ళని=వారిని అతను=అతడు మనల్ని=మనలను మిమ్మల్ని=మిమ్మును మమ్మల్ని=మమ్మును కోసం=కొరకు నుంచి=నుండి దగ్గర=యొద్ద దగ్గరకు=యొద్దకు
        ఎందుకంటే=ఏలయనగా ఉంటే=ఉన్నయెడల వస్తాను=వచ్చెదను వస్తాడు=వచ్చును ఇస్తాను=ఇచ్చెదను ఇస్తాడు=ఇచ్చును చేస్తాను=చేసెదను చేస్తాడు=చేయును
        ఆమెన్=ఆమేన్ గుడ్డి=గ్రుడ్డి పేదవారు=బీదలు పేదవాళ్ళు=బీదలు బాప్టిజం=బాప్తిస్మము పక్షవాతం=పక్షవాయువు పదకొండు=పదునొకండు పన్నెండు=పండ్రెండు పద్నాలుగు=పదునాలుగు పదిహేను=పదునైదు పదహారు=పదునారు పదిహేడు=పదునేడు
        పద్దెనిమిది=పదునెనిమిది ఇరవై=ఇరువది ముప్పై=ముప్పది నలభై=నలువది యాభై=ఏబది అరవై=అరువది డెబ్బై=డెబ్బది ఎనభై=ఎనుబది తొంభై=తొంబది
        """
    ).associate { (today, bible) -> stemOf(today) to bible }

    private fun stemOf(word: String) = TeluguSounds.of(word).removeSuffix("్").removeSuffix("ు")

    private val CASES = listOf("", "లో", "లోని", "కు", "కి", "ను", "ని", "నకు", "తో", "నుండి", "పై", "యొక్క")
        .flatMap { listOf(it, "్$it", "ు$it") }.map(TeluguSounds::of).toSet()

    private fun pairs(list: String): List<Pair<String, String>> =
        list.trim().split(Regex("\\s+")).map { it.substringBefore('=') to it.substringAfter('=') }
}
