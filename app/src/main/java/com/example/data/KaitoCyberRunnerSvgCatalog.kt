package com.example.data

import com.example.engine.CharacterPackImporter
import com.example.model.*

/**
 * Built-in 5-angle HD SVG demo character ("Kaito CyberRunner") ported 1:1 from the
 * FrameCraft Studio 36-slot `studio_v1` AndroidSVG 1.4 compliant vector generator.
 *
 * Supports all 5 canonical viewing angles (`FRONT`, `3/4 FRONT`, `SIDE`, `3/4 BACK`, `BACK`)
 * with directional head, flowing anime hair, perspective headphones, layered tech scarf,
 * cyber techwear jacket, anime eyes/brows/lips, seamless dual-side R/L limbs & shoes, and 6 hands.
 */
object KaitoCyberRunnerSvgCatalog {

    const val CHARACTER_ID = "bundled_hd_kaito_cyberrunner"
    const val DISPLAY_NAME = "Kaito CyberRunner (HD SVG)"
    const val TEXTURE_NAME = "Kaito_CyberRunner"
    const val ASSET_FOLDER = "characters/hd_kaito_cyberrunner"
    const val ASSET_URI_PREFIX = "${CharacterPackImporter.ASSET_URI_PREFIX}$ASSET_FOLDER/"

    fun assetFileNameForOrientation(orientation: CharacterOrientation): String = when (orientation) {
        CharacterOrientation.FRONT -> "atlas.svg"
        CharacterOrientation.THREE_QUARTER_FRONT -> "atlas_34_front.svg"
        CharacterOrientation.SIDE -> "atlas_side.svg"
        CharacterOrientation.THREE_QUARTER_BACK -> "atlas_34_back.svg"
        CharacterOrientation.BACK -> "atlas_back.svg"
    }

    fun assetUriForOrientation(orientation: CharacterOrientation): String =
        "$ASSET_URI_PREFIX${assetFileNameForOrientation(orientation)}"

    fun isKaitoAssetPath(path: String?): Boolean =
        !path.isNullOrBlank() && path.startsWith(ASSET_URI_PREFIX)

    /**
     * Resolves a directional angle SVG path when rendering a multi-angle bundled character
     * (such as Kaito CyberRunner). Returns [basePath] unchanged for all other characters.
     */
    fun resolveAngleAtlasPath(basePath: String?, orientation: CharacterOrientation): String? {
        if (basePath.isNullOrBlank()) return basePath
        if (basePath.startsWith(ASSET_URI_PREFIX)) {
            return assetUriForOrientation(orientation)
        }
        return basePath
    }

    fun buildRigConfig(orientation: CharacterOrientation = CharacterOrientation.FRONT): SpriteAtlasRigConfig {
        val pose = AtlasPoseTemplate.fromOrientation(orientation)
        val allAnglePaths = CharacterOrientation.entries.associate { orient ->
            orient.name to assetUriForOrientation(orient)
        }
        return SpriteAtlasRigConfig(
            poseTemplate = pose,
            resolutionPx = 2048,
            textureName = TEXTURE_NAME,
            renderMode = "SVG",
            importedFullSheetPath = assetUriForOrientation(orientation),
            inlineAtlasSvg = generateAngleAtlasSvg(orientation),
            schemaType = AtlasSchemaType.STUDIO_V1_36.id,
            rigFit = RigFitConfig(),
            angleAtlasPaths = allAnglePaths
        )
    }

    /**
     * Generates a 100% AndroidSVG 1.4 compliant 2048x2048 36-slot `studio_v1` vector atlas SVG
     * for [orientation] (`FRONT`, `3/4 FRONT`, `SIDE`, `3/4 BACK`, or `BACK`).
     * Zero CSS `rgba()`, pure hex colors + `fill-opacity`/`stroke-opacity`, and clean outer
     * `<g id="slot_...">` wrappers with transforms strictly on inner `<g transform="...">`.
     */
    fun generateAngleAtlasSvg(orientation: CharacterOrientation): String {
        val p = when (orientation) {
            CharacterOrientation.FRONT -> "FRONT"
            CharacterOrientation.THREE_QUARTER_FRONT -> "3_4_FRONT"
            CharacterOrientation.SIDE -> "SIDE"
            CharacterOrientation.THREE_QUARTER_BACK -> "3_4_BACK"
            CharacterOrientation.BACK -> "BACK"
        }
        val isSide = orientation == CharacterOrientation.SIDE
        val isThreeQuarterFront = orientation == CharacterOrientation.THREE_QUARTER_FRONT
        val isThreeQuarterBack = orientation == CharacterOrientation.THREE_QUARTER_BACK
        val isBack = orientation == CharacterOrientation.BACK

        val headSvg = when {
            isSide -> """
          <path d="M456,74 C526,70 582,110 590,174 C594,198 612,216 606,228 C600,236 590,238 591,252 C591,268 584,288 570,304 C546,328 490,334 446,312 C412,294 398,242 400,180 C402,120 422,78 456,74 Z" fill="url(#${p}_skin)" stroke="#1E293B" stroke-width="5" stroke-linejoin="round"/>
          <path d="M448,132 C492,148 548,148 586,162 C578,118 532,82 464,82 Z" fill="#E6AD87" fill-opacity="0.34"/>
          <path d="M532,292 C562,286 582,268 588,250 C586,282 568,308 538,318 C508,328 468,324 444,308 C478,312 508,302 532,292 Z" fill="#E6AD87" fill-opacity="0.56"/>
          <path d="M594,224 Q584,230 586,236" fill="none" stroke="#C58868" stroke-width="3" stroke-linecap="round"/>
          <ellipse cx="550" cy="238" rx="18" ry="8" fill="#FB7185" fill-opacity="0.26"/>
            """.trimIndent()

            isThreeQuarterFront -> """
          <path d="M498,70 C568,70 606,126 602,202 C598,256 564,316 514,334 C466,340 416,294 400,228 C386,162 418,70 498,70 Z" fill="url(#${p}_skin)" stroke="#1E293B" stroke-width="5" stroke-linejoin="round"/>
          <path d="M412,148 C452,130 546,130 594,154 C584,104 544,74 498,74 C446,74 416,108 412,148 Z" fill="#E6AD87" fill-opacity="0.32"/>
          <path d="M410,236 C430,296 474,330 520,328 C478,318 442,286 424,236 Z" fill="#E6AD87" fill-opacity="0.54"/>
          <path d="M536,198 Q544,218 533,228" fill="none" stroke="#C58868" stroke-width="3.6" stroke-linecap="round"/>
          <ellipse cx="527" cy="229" rx="5" ry="2.5" fill="#C58868" fill-opacity="0.5"/>
          <ellipse cx="470" cy="238" rx="17" ry="8" fill="#FB7185" fill-opacity="0.26"/>
          <ellipse cx="568" cy="236" rx="13" ry="7" fill="#FB7185" fill-opacity="0.24"/>
          <path d="M496,306 Q514,312 530,304" fill="none" stroke="#E6AD87" stroke-width="4" stroke-linecap="round"/>
            """.trimIndent()

            isThreeQuarterBack -> """
          <path d="M500,72 C572,72 608,130 602,206 C596,268 552,324 498,328 C444,324 402,270 398,206 C394,132 430,72 500,72 Z" fill="url(#${p}_hair)" stroke="#0F172A" stroke-width="5"/>
          <path d="M406,192 C404,242 424,294 466,318 C444,302 432,262 438,214 C442,196 422,184 406,192 Z" fill="url(#${p}_skin)" stroke="#1E293B" stroke-width="4.5" stroke-linejoin="round"/>
          <path d="M428,148 C458,116 550,116 584,152 C548,136 462,136 428,148 Z" fill="#38BDF8" fill-opacity="0.5"/>
          <path d="M448,162 C476,144 536,144 566,164 C536,154 476,154 448,162 Z" fill="#7DD3FC" fill-opacity="0.35"/>
            """.trimIndent()

            isBack -> """
          <path d="M500,72 C572,72 608,130 606,204 C602,268 558,322 500,326 C442,322 398,268 394,204 C392,130 428,72 500,72 Z" fill="url(#${p}_hair)" stroke="#0F172A" stroke-width="5"/>
          <path d="M426,144 C462,116 538,116 574,144 C538,132 462,132 426,144 Z" fill="#38BDF8" fill-opacity="0.5"/>
          <path d="M426,256 C448,296 474,314 500,316 C526,314 552,296 574,256 C550,276 526,284 500,284 C474,284 450,276 426,256 Z" fill="#0F172A" fill-opacity="0.42"/>
            """.trimIndent()

            else -> """
          <path d="M500,70 C570,70 608,126 604,202 C598,262 554,324 500,336 C446,324 402,262 396,202 C392,126 430,70 500,70 Z" fill="url(#${p}_skin)" stroke="#1E293B" stroke-width="5" stroke-linejoin="round"/>
          <path d="M408,150 C446,130 554,130 592,150 C584,102 546,74 500,74 C454,74 416,102 408,150 Z" fill="#E6AD87" fill-opacity="0.3"/>
          <path d="M406,244 C426,294 466,326 500,332 C534,326 574,294 594,244 C568,286 534,312 500,316 C466,312 432,286 406,244 Z" fill="#E6AD87" fill-opacity="0.5"/>
          <path d="M499,206 Q506,222 498,229" fill="none" stroke="#C58868" stroke-width="3.5" stroke-linecap="round"/>
          <ellipse cx="496" cy="230" rx="5.5" ry="2.5" fill="#C58868" fill-opacity="0.45"/>
          <path d="M484,306 Q500,313 516,306" fill="none" stroke="#E6AD87" stroke-width="4" stroke-linecap="round"/>
          <ellipse cx="444" cy="236" rx="17" ry="8" fill="#FB7185" fill-opacity="0.28"/>
          <ellipse cx="556" cy="236" rx="17" ry="8" fill="#FB7185" fill-opacity="0.28"/>
            """.trimIndent()
        }

        val hairBackSvg = if (isSide) {
            """<path d="M196,60 C114,62 48,124 44,220 C40,296 64,358 106,406 C126,386 140,362 152,338 C164,368 176,396 196,416 C236,374 274,318 286,244 C298,172 266,58 196,60 Z" fill="url(#${p}_hairDark)" stroke="#0F172A" stroke-width="5" stroke-linejoin="round"/>
           <path d="M84,186 C98,248 120,302 154,344 C126,308 108,256 102,184 Z" fill="#38BDF8" fill-opacity="0.34"/>"""
        } else {
            """<path d="M180,52 C104,54 46,120 42,216 C38,296 58,360 94,412 C116,386 134,362 148,334 C158,366 168,396 180,418 C192,396 202,366 212,334 C226,362 244,386 266,412 C302,360 322,296 318,216 C314,120 256,54 180,52 Z" fill="url(#${p}_hairDark)" stroke="#0F172A" stroke-width="5" stroke-linejoin="round"/>
           <path d="M98,166 C130,144 230,144 262,166 C230,158 130,158 98,166 Z" fill="#38BDF8" fill-opacity="0.42"/>"""
        }

        val hairFrontSvg = when {
            isBack || isThreeQuarterBack -> """<path d="M684,132 C700,58 754,32 810,32 C866,32 920,58 936,132 C944,174 942,212 928,242 C906,220 888,204 872,186 C862,218 846,246 828,266 C818,240 812,216 810,194 C808,216 802,240 792,266 C774,246 758,218 748,186 C732,204 714,220 692,242 C678,212 676,174 684,132 Z" fill="url(#${p}_hair)" stroke="#0F172A" stroke-width="5" stroke-linejoin="round"/>
           <path d="M718,116 C764,88 856,88 902,116 C856,104 764,104 718,116 Z" fill="#38BDF8" fill-opacity="0.68"/>
           <path d="M746,128 C782,110 838,110 874,128 C838,120 782,120 746,128 Z" fill="#7DD3FC" fill-opacity="0.45"/>"""

            isSide -> """<path d="M692,134 C710,56 786,28 858,42 C910,52 946,92 954,158 C942,186 926,208 908,224 C904,192 894,166 878,144 C866,184 846,216 822,238 C814,196 798,162 778,138 C762,174 742,204 718,226 C700,202 686,170 692,134 Z" fill="url(#${p}_hair)" stroke="#0F172A" stroke-width="5" stroke-linejoin="round"/>
           <path d="M746,102 C804,78 874,84 918,116 C872,102 806,96 746,102 Z" fill="#38BDF8" fill-opacity="0.72"/>
           <path d="M792,38 Q816,12 842,36" fill="url(#${p}_hair)" stroke="#0F172A" stroke-width="4.5" stroke-linecap="round"/>"""

            else -> """<path d="M680,134 C698,58 752,30 810,30 C868,30 922,58 940,134 C948,170 944,204 932,226 C914,196 900,172 886,152 C878,188 864,218 846,238 C838,196 826,164 810,144 C794,164 782,196 774,238 C756,218 742,188 734,152 C720,172 706,196 688,226 C676,204 672,170 680,134 Z" fill="url(#${p}_hair)" stroke="#0F172A" stroke-width="5" stroke-linejoin="round"/>
           <path d="M718,108 C766,80 854,80 902,108 C854,96 766,96 718,108 Z" fill="#38BDF8" fill-opacity="0.76"/>
           <path d="M750,122 C784,106 836,106 870,122 C836,114 784,114 750,122 Z" fill="#7DD3FC" fill-opacity="0.45"/>
           <path d="M792,34 Q814,6 832,36" fill="url(#${p}_hair)" stroke="#0F172A" stroke-width="4.5" stroke-linejoin="round"/>"""
        }

        val torsoSvg = when {
            isSide -> """
          <path d="M1076,56 L1212,56 C1246,72 1264,132 1260,236 L1248,452 L1056,452 L1042,236 C1038,136 1050,74 1076,56 Z" fill="url(#${p}_jacket)" stroke="#0F172A" stroke-width="6" stroke-linejoin="round"/>
          <path d="M1046,236 L1096,236 L1108,450 L1058,450 Z" fill="#0F172A" fill-opacity="0.34"/>
          <path d="M1196,60 L1224,450 L1188,450 L1164,60 Z" fill="#F59E0B" fill-opacity="0.92"/>
          <path d="M1066,118 L1246,118" stroke="#38BDF8" stroke-width="6" stroke-linecap="round"/>
          <rect x="1102" y="298" width="76" height="68" rx="8" fill="#111827" stroke="#334155" stroke-width="4.5"/>
          <path d="M1102,318 L1178,318" stroke="#F59E0B" stroke-width="5"/>
          <rect x="1050" y="404" width="204" height="48" rx="10" fill="#0F172A" stroke="#1E293B" stroke-width="4"/>
          <rect x="1196" y="414" width="38" height="26" rx="5" fill="#F59E0B"/>
            """.trimIndent()

            isBack || isThreeQuarterBack -> """
          <path d="M1032,68 C1084,42 1216,42 1268,68 L1302,164 L1276,452 L1024,452 L998,164 Z" fill="url(#${p}_jacket)" stroke="#0F172A" stroke-width="6" stroke-linejoin="round"/>
          <path d="M1006,166 L1068,176 L1058,448 L1026,448 Z M1294,166 L1232,176 L1242,448 L1274,448 Z" fill="#0F172A" fill-opacity="0.32"/>
          <path d="M1066,76 C1106,120 1194,120 1234,76 L1212,46 C1176,68 1124,68 1088,46 Z" fill="#0F172A" stroke="#38BDF8" stroke-width="4.5"/>
          <polygon points="1150,148 1210,208 1150,268 1090,208" fill="#0F172A" fill-opacity="0.55" stroke="#F59E0B" stroke-width="8"/>
          <polygon points="1150,176 1182,208 1150,240 1118,208" fill="url(#${p}_cyanGlow)"/>
          <path d="M1044,308 L1256,308" stroke="#334155" stroke-width="4" stroke-dasharray="14 10"/>
          <rect x="1026" y="398" width="248" height="54" rx="10" fill="#0F172A" stroke="#1E293B" stroke-width="4"/>
          <path d="M1048,424 L1252,424" stroke="#F59E0B" stroke-width="6" stroke-linecap="round"/>
            """.trimIndent()

            else -> {
                val shift = if (isThreeQuarterFront) 20 else 0
                """
          <path d="M1032,68 C1084,42 1216,42 1268,68 L1298,162 L1270,452 L1030,452 L1002,162 Z" fill="url(#${p}_jacket)" stroke="#0F172A" stroke-width="5.5" stroke-linejoin="round"/>
          <path d="M1006,162 L1056,174 L1052,448 L1032,448 Z M1294,162 L1244,174 L1248,448 L1268,448 Z" fill="#0F172A" fill-opacity="0.28"/>
          <path d="M${1098 + shift},52 L${1150 + shift},166 L${1202 + shift},52 Z" fill="#F8FAFC" stroke="#0F172A" stroke-width="4.5"/>
          <path d="M${1114 + shift},56 L${1150 + shift},136 L${1186 + shift},56 Z" fill="#CBD5E1" fill-opacity="0.55"/>
          <path d="M${1150 + shift},164 L${1150 + shift},448" stroke="#F59E0B" stroke-width="7.5" stroke-linecap="round"/>
          <rect x="${1141 + shift}" y="176" width="18" height="28" rx="5" fill="#FBBF24" stroke="#0F172A" stroke-width="3.5"/>
          <path d="M1046,118 L1108,184 M1254,118 L1192,184" stroke="#38BDF8" stroke-width="6" stroke-linecap="round"/>
          <path d="M1054,310 L1124,310 L1116,378 L1048,378 Z" fill="#0F172A" stroke="#334155" stroke-width="4"/>
          <path d="M1054,328 L1122,328" stroke="#F59E0B" stroke-width="4.5"/>
          <path d="M1176,310 L1246,310 L1252,378 L1184,378 Z" fill="#0F172A" stroke="#334155" stroke-width="4"/>
          <path d="M1178,328 L1246,328" stroke="#F59E0B" stroke-width="4.5"/>
          <rect x="1030" y="402" width="240" height="50" rx="10" fill="#0F172A" stroke="#1E293B" stroke-width="4"/>
          <rect x="${1124 + shift}" y="412" width="52" height="30" rx="7" fill="#F59E0B" stroke="#0F172A" stroke-width="3.5"/>
          <rect x="${1138 + shift}" y="420" width="24" height="14" rx="4" fill="#38BDF8"/>
                """.trimIndent()
            }
        }

        val headphoneSvg = when {
            isSide -> """
          <path d="M1500,32 C1526,32 1544,86 1534,154" fill="none" stroke="#1E293B" stroke-width="24" stroke-linecap="round"/>
          <path d="M1502,42 C1522,46 1534,92 1528,150" fill="none" stroke="#F59E0B" stroke-width="8" stroke-linecap="round"/>
          <ellipse cx="1512" cy="176" rx="44" ry="54" fill="#0F172A" stroke="#38BDF8" stroke-width="6"/>
          <ellipse cx="1512" cy="176" rx="26" ry="34" fill="#1E293B" stroke="#334155" stroke-width="4"/>
          <circle cx="1512" cy="176" r="12" fill="#F59E0B"/>
            """.trimIndent()

            isThreeQuarterFront || isThreeQuarterBack -> """
          <path d="M1392,178 C1402,74 1456,34 1522,36 C1574,38 1612,78 1622,164" fill="none" stroke="#1E293B" stroke-width="20" stroke-linecap="round"/>
          <path d="M1402,168 C1412,84 1460,48 1520,50 C1566,52 1600,86 1610,156" fill="none" stroke="#F59E0B" stroke-width="7" stroke-linecap="round"/>
          <rect x="1368" y="132" width="46" height="86" rx="20" fill="#0F172A" stroke="#38BDF8" stroke-width="5"/>
          <circle cx="1391" cy="175" r="11" fill="#F59E0B"/>
          <rect x="1604" y="138" width="28" height="72" rx="14" fill="#0F172A" stroke="#38BDF8" stroke-width="4.5"/>
          <circle cx="1618" cy="174" r="7" fill="#F59E0B"/>
            """.trimIndent()

            else -> """
          <path d="M1384,182 C1394,74 1446,34 1510,34 C1574,34 1626,74 1636,182" fill="none" stroke="#1E293B" stroke-width="20" stroke-linecap="round"/>
          <path d="M1396,172 C1406,84 1452,48 1510,48 C1568,48 1614,84 1624,172" fill="none" stroke="#F59E0B" stroke-width="7" stroke-linecap="round"/>
          <rect x="1364" y="134" width="44" height="84" rx="18" fill="#0F172A" stroke="#38BDF8" stroke-width="5"/>
          <rect x="1612" y="134" width="44" height="84" rx="18" fill="#0F172A" stroke="#38BDF8" stroke-width="5"/>
          <circle cx="1386" cy="176" r="10" fill="#F59E0B"/>
          <circle cx="1634" cy="176" r="10" fill="#F59E0B"/>
            """.trimIndent()
        }

        val scarfSvg = when {
            isSide -> """
          <path d="M1452,344 L1370,418 L1412,452 L1484,368 Z" fill="#B45309" stroke="#0F172A" stroke-width="5" stroke-linejoin="round"/>
          <path d="M1446,308 C1494,288 1564,290 1602,316 L1596,368 C1546,386 1482,384 1442,366 Z" fill="url(#${p}_scarf)" stroke="#0F172A" stroke-width="5" stroke-linejoin="round"/>
          <path d="M1446,348 C1492,364 1550,364 1594,348 L1592,366 C1546,382 1484,380 1444,364 Z" fill="#B45309" fill-opacity="0.55"/>
          <path d="M1460,330 C1504,316 1554,318 1588,332" fill="none" stroke="#FEF08A" stroke-width="5.5" stroke-linecap="round"/>
            """.trimIndent()

            isBack || isThreeQuarterBack -> """
          <path d="M1426,352 L1392,456 L1448,464 L1476,364 Z" fill="#B45309" stroke="#0F172A" stroke-width="5" stroke-linejoin="round"/>
          <path d="M1394,310 C1458,284 1582,284 1646,310 L1650,360 C1584,382 1456,382 1390,360 Z" fill="url(#${p}_scarf)" stroke="#0F172A" stroke-width="5" stroke-linejoin="round"/>
          <path d="M1394,344 C1460,364 1580,364 1646,344 L1648,358 C1582,378 1458,378 1392,358 Z" fill="#B45309" fill-opacity="0.5"/>
          <path d="M1412,330 C1472,312 1568,312 1628,330" fill="none" stroke="#FEF08A" stroke-width="5.5" stroke-linecap="round"/>
            """.trimIndent()

            else -> """
          <path d="M1558,354 L1628,454 L1564,464 L1514,376 Z" fill="#B45309" stroke="#0F172A" stroke-width="5" stroke-linejoin="round"/>
          <path d="M1566,374 L1612,442" stroke="#FEF08A" stroke-width="4.5" stroke-linecap="round" stroke-opacity="0.7"/>
          <path d="M1386,310 C1452,280 1588,280 1654,310 L1660,366 C1590,396 1450,396 1380,366 Z" fill="url(#${p}_scarf)" stroke="#0F172A" stroke-width="5" stroke-linejoin="round"/>
          <path d="M1386,348 C1454,376 1586,376 1654,348 L1658,364 C1588,392 1452,392 1382,364 Z" fill="#B45309" fill-opacity="0.52"/>
          <path d="M1406,332 C1470,310 1570,310 1634,332" fill="none" stroke="#FEF08A" stroke-width="5.5" stroke-linecap="round"/>
            """.trimIndent()
        }

        return """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 2048 2048" width="2048" height="2048">
  <defs>
    <linearGradient id="${p}_skin" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#FFEAD5"/>
      <stop offset="100%" stop-color="#F9CFAF"/>
    </linearGradient>
    <linearGradient id="${p}_hair" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#273652"/>
      <stop offset="60%" stop-color="#1E293B"/>
      <stop offset="100%" stop-color="#0F172A"/>
    </linearGradient>
    <linearGradient id="${p}_hairDark" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#1E293B"/>
      <stop offset="100%" stop-color="#0B1120"/>
    </linearGradient>
    <linearGradient id="${p}_jacket" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0%" stop-color="#334155"/>
      <stop offset="55%" stop-color="#1E293B"/>
      <stop offset="100%" stop-color="#0F172A"/>
    </linearGradient>
    <linearGradient id="${p}_pants" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#1E293B"/>
      <stop offset="100%" stop-color="#0F172A"/>
    </linearGradient>
    <linearGradient id="${p}_iris" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#D97706"/>
      <stop offset="55%" stop-color="#F59E0B"/>
      <stop offset="100%" stop-color="#FDE047"/>
    </linearGradient>
    <linearGradient id="${p}_cyanGlow" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0%" stop-color="#7DD3FC"/>
      <stop offset="100%" stop-color="#0284C7"/>
    </linearGradient>
    <linearGradient id="${p}_scarf" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#FBBF24"/>
      <stop offset="65%" stop-color="#F59E0B"/>
      <stop offset="100%" stop-color="#D97706"/>
    </linearGradient>
    <linearGradient id="${p}_shoe" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#FFFFFF"/>
      <stop offset="60%" stop-color="#E2E8F0"/>
      <stop offset="100%" stop-color="#CBD5E1"/>
    </linearGradient>
  </defs>

  <!-- ==================== BAND 1 (0..512): HEAD, NECK, TORSO & ACCESSORIES ==================== -->
  <g id="slot_head"><g transform="translate(-300, 46)">$headSvg</g></g>

  <g id="slot_neck"><g transform="translate(-410, -126)">
    <path d="M842,312 C842,292 918,292 918,312 L926,436 C902,454 858,454 834,436 Z" fill="url(#${p}_skin)"/>
    <path d="M842,312 L834,436 M918,312 L926,436" fill="none" stroke="#1E293B" stroke-width="6" stroke-linecap="round"/>
    <path d="M842,314 L918,314 L916,360 C892,382 868,382 844,360 Z" fill="#E6AD87" fill-opacity="0.78"/>
    <path d="M862,386 Q880,398 898,386" fill="none" stroke="#C88D6B" stroke-width="4" stroke-linecap="round" stroke-opacity="0.65"/>
  </g></g>

  <g id="slot_torso"><g transform="translate(-380, 8)">$torsoSvg</g></g>

  <g id="slot_hair_front"><g transform="translate(313, 2)">$hairFrontSvg</g></g>

  <g id="slot_ear"><g transform="translate(350, -10)">
    <path d="M726,314 C692,314 674,346 678,382 C682,414 702,432 728,426 C748,422 762,396 762,366 C762,334 748,314 726,314 Z" fill="url(#${p}_skin)" stroke="#1E293B" stroke-width="6"/>
    <path d="M730,336 C704,340 694,368 704,396 C714,412 732,410 742,392 Z" fill="#E6AD87" fill-opacity="0.62"/>
    <path d="M728,342 C708,346 700,368 708,392 C714,404 726,404 736,392" fill="none" stroke="#C88D6B" stroke-width="5" stroke-linecap="round"/>
  </g></g>

  <g id="slot_hair_back"><g transform="translate(1250, 15)">$hairBackSvg</g></g>

  <g id="slot_accessory_head"><g transform="translate(295, 13)">$headphoneSvg</g></g>

  <g id="slot_accessory_body"><g transform="translate(290, 0)">$scarfSvg</g></g>

  <!-- ==================== BAND 2 (512..1024): EYES, BROWS & LIPS ==================== -->
  <g id="slot_eye_white">
    <path d="M58,642 C72,590 122,574 176,582 C206,588 224,612 226,644 C218,684 186,706 140,706 C94,706 64,682 58,642 Z" fill="#FFFFFF" stroke="#1E293B" stroke-width="5"/>
    <path d="M64,614 C96,590 168,588 214,614 C178,604 102,604 64,614 Z" fill="#CBD5E1" fill-opacity="0.65"/>
    <path d="M48,634 C72,576 132,562 194,578 C216,584 228,600 234,618" fill="none" stroke="#0F172A" stroke-width="15" stroke-linecap="round"/>
    <path d="M98,704 C132,712 164,710 190,698" fill="none" stroke="#1E293B" stroke-width="4.5" stroke-linecap="round"/>
  </g>

  <g id="slot_eyeball">
    <ellipse cx="360" cy="644" rx="46" ry="55" fill="url(#${p}_iris)" stroke="#0F172A" stroke-width="6.5"/>
    <path d="M316,634 C326,592 394,592 404,634 C384,616 336,616 316,634 Z" fill="#78350F" fill-opacity="0.78"/>
    <ellipse cx="360" cy="644" rx="21" ry="27" fill="#0F172A"/>
    <path d="M326,672 C346,694 374,694 394,672 C376,680 344,680 326,672 Z" fill="#FEF08A"/>
    <circle cx="338" cy="614" r="15" fill="#FFFFFF"/>
    <circle cx="383" cy="664" r="8" fill="#FFFFFF" fill-opacity="0.94"/>
    <circle cx="348" cy="634" r="4.5" fill="#FFFFFF" fill-opacity="0.82"/>
  </g>

  <g id="slot_eyelid">
    <path d="M498,642 C536,674 624,674 666,636" fill="none" stroke="#0F172A" stroke-width="15" stroke-linecap="round"/>
    <path d="M518,618 C548,634 614,634 648,616" fill="none" stroke="#C88D6B" stroke-width="5" stroke-linecap="round"/>
    <path d="M648,648 L670,660 M630,658 L646,672" stroke="#0F172A" stroke-width="6.5" stroke-linecap="round"/>
  </g>

  <g id="slot_brow_neutral"><g transform="translate(39, 0)">
    <path d="M742,642 C796,608 872,608 922,630 C872,622 798,624 742,642 Z" fill="#1E293B" stroke="#0F172A" stroke-width="3" stroke-linejoin="round"/>
  </g></g>

  <g id="slot_brow_happy"><g transform="translate(89, 0)">
    <path d="M1002,648 C1050,588 1134,588 1182,638 C1132,606 1054,606 1002,648 Z" fill="#1E293B" stroke="#0F172A" stroke-width="3" stroke-linejoin="round"/>
  </g></g>

  <g id="slot_brow_angry"><g transform="translate(141, 0)">
    <path d="M1260,598 L1438,654 L1428,668 L1264,616 Z" fill="#1E293B" stroke="#0F172A" stroke-width="3" stroke-linejoin="round"/>
  </g></g>

  <g id="slot_brow_scared"><g transform="translate(191, 0)">
    <path d="M1520,660 C1574,622 1640,598 1698,596 C1642,614 1578,636 1520,660 Z" fill="#1E293B" stroke="#0F172A" stroke-width="3" stroke-linejoin="round"/>
  </g></g>

  <g id="slot_lip_neutral"><g transform="translate(60, 10)">
    <path d="M90,852 C128,864 172,864 210,850" fill="none" stroke="#9F4A4A" stroke-width="10" stroke-linecap="round"/>
  </g></g>

  <g id="slot_lip_happy"><g transform="translate(180, 10)">
    <path d="M336,826 C378,898 442,898 484,826 C440,842 380,842 336,826 Z" fill="#FB7185" stroke="#881337" stroke-width="8" stroke-linejoin="round"/>
    <path d="M354,834 C390,844 430,844 466,834 L458,850 C426,858 394,858 362,850 Z" fill="#FFFFFF"/>
  </g></g>

  <g id="slot_lip_angry"><g transform="translate(300, 10)">
    <path d="M598,874 C638,818 702,818 742,874 C702,866 638,866 598,874 Z" fill="#9F1239" stroke="#4C0519" stroke-width="8" stroke-linejoin="round"/>
    <path d="M622,852 L718,852" stroke="#FFFFFF" stroke-width="12" stroke-linecap="round"/>
  </g></g>

  <g id="slot_lip_scared"><g transform="translate(419, 10)">
    <path d="M858,866 C878,838 906,862 930,846 C954,830 982,864 1004,846" fill="none" stroke="#9F4A4A" stroke-width="11" stroke-linecap="round"/>
    <ellipse cx="932" cy="868" rx="34" ry="18" fill="#881337" fill-opacity="0.85" stroke="#4C0519" stroke-width="6"/>
  </g></g>

  <g id="slot_lip_shock"><g transform="translate(540, 13)">
    <ellipse cx="1190" cy="852" rx="44" ry="52" fill="#881337" stroke="#4C0519" stroke-width="8"/>
    <ellipse cx="1190" cy="878" rx="28" ry="18" fill="#FB7185"/>
    <path d="M1162,816 C1180,824 1200,824 1218,816" stroke="#FFFFFF" stroke-width="9" stroke-linecap="round"/>
  </g></g>

  <!-- ==================== BAND 3 (1024..1536): SEAMLESS DUAL-SIDE R/L ARMS, LEGS & FOOTWEAR ==================== -->
  <g id="slot_arm_upper"><g transform="translate(-54, 10)">
    <path d="M108,1134 C108,1064 232,1064 232,1134 L240,1392 C240,1454 100,1454 100,1392 Z" fill="url(#${p}_jacket)"/>
    <path d="M108,1134 L100,1392 M232,1134 L240,1392" fill="none" stroke="#0F172A" stroke-width="6" stroke-linecap="round"/>
    <path d="M196,1130 L232,1140 L238,1388 L204,1392 Z" fill="#0F172A" fill-opacity="0.26"/>
    <rect x="136" y="1162" width="68" height="44" rx="10" fill="#0F172A" fill-opacity="0.6" stroke="#38BDF8" stroke-width="4.5"/>
    <path d="M104,1356 L236,1356" stroke="#F59E0B" stroke-width="13" stroke-linecap="round"/>
    <path d="M170,1224 L170,1334" stroke="#38BDF8" stroke-width="6" stroke-linecap="round" stroke-opacity="0.78"/>
  </g></g>

  <g id="slot_l_arm_upper"><g transform="translate(482, 10) scale(-1, 1)">
    <path d="M108,1134 C108,1064 232,1064 232,1134 L240,1392 C240,1454 100,1454 100,1392 Z" fill="url(#${p}_jacket)"/>
    <path d="M108,1134 L100,1392 M232,1134 L240,1392" fill="none" stroke="#0F172A" stroke-width="6" stroke-linecap="round"/>
    <path d="M196,1130 L232,1140 L238,1388 L204,1392 Z" fill="#0F172A" fill-opacity="0.26"/>
    <rect x="136" y="1162" width="68" height="44" rx="10" fill="#0F172A" fill-opacity="0.6" stroke="#38BDF8" stroke-width="4.5"/>
    <path d="M104,1356 L236,1356" stroke="#F59E0B" stroke-width="13" stroke-linecap="round"/>
    <path d="M170,1224 L170,1334" stroke="#38BDF8" stroke-width="6" stroke-linecap="round" stroke-opacity="0.78"/>
  </g></g>

  <g id="slot_arm_lower"><g transform="translate(72, 10)">
    <path d="M392,1218 L488,1218 L477,1412 C477,1452 403,1452 403,1412 Z" fill="url(#${p}_skin)"/>
    <path d="M392,1226 L488,1226 L486,1258 C460,1268 420,1268 394,1258 Z" fill="#E6AD87" fill-opacity="0.65"/>
    <path d="M392,1224 L403,1412 M488,1224 L477,1412" fill="none" stroke="#1E293B" stroke-width="6" stroke-linecap="round"/>
    <path d="M388,1130 C388,1066 492,1066 492,1130 L492,1224 L388,1224 Z" fill="url(#${p}_jacket)"/>
    <path d="M388,1130 L388,1224 M492,1130 L492,1224" fill="none" stroke="#0F172A" stroke-width="6" stroke-linecap="round"/>
    <rect x="384" y="1198" width="112" height="28" rx="9" fill="#F59E0B" stroke="#0F172A" stroke-width="5"/>
    <path d="M396,1212 L484,1212" stroke="#FEF08A" stroke-width="3.5" stroke-linecap="round"/>
  </g></g>

  <g id="slot_l_arm_lower"><g transform="translate(1148, 10) scale(-1, 1)">
    <path d="M392,1218 L488,1218 L477,1412 C477,1452 403,1452 403,1412 Z" fill="url(#${p}_skin)"/>
    <path d="M392,1226 L488,1226 L486,1258 C460,1268 420,1268 394,1258 Z" fill="#E6AD87" fill-opacity="0.65"/>
    <path d="M392,1224 L403,1412 M488,1224 L477,1412" fill="none" stroke="#1E293B" stroke-width="6" stroke-linecap="round"/>
    <path d="M388,1130 C388,1066 492,1066 492,1130 L492,1224 L388,1224 Z" fill="url(#${p}_jacket)"/>
    <path d="M388,1130 L388,1224 M492,1130 L492,1224" fill="none" stroke="#0F172A" stroke-width="6" stroke-linecap="round"/>
    <rect x="384" y="1198" width="112" height="28" rx="9" fill="#F59E0B" stroke="#0F172A" stroke-width="5"/>
    <path d="M396,1212 L484,1212" stroke="#FEF08A" stroke-width="3.5" stroke-linecap="round"/>
  </g></g>

  <g id="slot_leg_upper"><g transform="translate(181, 10)">
    <path d="M656,1134 C656,1058 824,1058 824,1134 L828,1412 C828,1476 652,1476 652,1412 Z" fill="url(#${p}_pants)"/>
    <path d="M656,1134 L652,1412 M824,1134 L828,1412" fill="none" stroke="#0F172A" stroke-width="6" stroke-linecap="round"/>
    <path d="M776,1124 L822,1134 L826,1408 L784,1418 Z" fill="#0F172A" fill-opacity="0.28"/>
    <path d="M680,1208 L798,1208 L802,1304 L676,1304 Z" fill="#0F172A" fill-opacity="0.72" stroke="#334155" stroke-width="4.5"/>
    <path d="M680,1232 L798,1232" stroke="#F59E0B" stroke-width="5"/>
    <path d="M740,1112 L740,1416" stroke="#334155" stroke-width="4.5" stroke-dasharray="14 10"/>
  </g></g>

  <g id="slot_l_leg_upper"><g transform="translate(1867, 10) scale(-1, 1)">
    <path d="M656,1134 C656,1058 824,1058 824,1134 L828,1412 C828,1476 652,1476 652,1412 Z" fill="url(#${p}_pants)"/>
    <path d="M656,1134 L652,1412 M824,1134 L828,1412" fill="none" stroke="#0F172A" stroke-width="6" stroke-linecap="round"/>
    <path d="M776,1124 L822,1134 L826,1408 L784,1418 Z" fill="#0F172A" fill-opacity="0.28"/>
    <path d="M680,1208 L798,1208 L802,1304 L676,1304 Z" fill="#0F172A" fill-opacity="0.72" stroke="#334155" stroke-width="4.5"/>
    <path d="M680,1232 L798,1232" stroke="#F59E0B" stroke-width="5"/>
    <path d="M740,1112 L740,1416" stroke="#334155" stroke-width="4.5" stroke-dasharray="14 10"/>
  </g></g>

  <g id="slot_leg_lower"><g transform="translate(304, 10)">
    <path d="M960,1136 C960,1064 1100,1064 1100,1136 L1084,1420 C1084,1472 976,1472 976,1420 Z" fill="url(#${p}_pants)"/>
    <path d="M960,1136 L976,1420 M1100,1136 L1084,1420" fill="none" stroke="#0F172A" stroke-width="6" stroke-linecap="round"/>
    <path d="M1056,1130 L1098,1136 L1082,1418 L1046,1422 Z" fill="#0F172A" fill-opacity="0.26"/>
    <path d="M976,1378 L1084,1378" stroke="#F59E0B" stroke-width="11" stroke-linecap="round"/>
    <path d="M982,1410 L1078,1410" stroke="#38BDF8" stroke-width="6.5" stroke-linecap="round"/>
  </g></g>

  <g id="slot_l_leg_lower"><g transform="translate(2564, 10) scale(-1, 1)">
    <path d="M960,1136 C960,1064 1100,1064 1100,1136 L1084,1420 C1084,1472 976,1472 976,1420 Z" fill="url(#${p}_pants)"/>
    <path d="M960,1136 L976,1420 M1100,1136 L1084,1420" fill="none" stroke="#0F172A" stroke-width="6" stroke-linecap="round"/>
    <path d="M1056,1130 L1098,1136 L1082,1418 L1046,1422 Z" fill="#0F172A" fill-opacity="0.26"/>
    <path d="M976,1378 L1084,1378" stroke="#F59E0B" stroke-width="11" stroke-linecap="round"/>
    <path d="M982,1410 L1078,1410" stroke="#38BDF8" stroke-width="6.5" stroke-linecap="round"/>
  </g></g>

  <g id="slot_foot"><g transform="translate(1740, 1320) scale(0.74) translate(-1867, -354)">
    <path d="M1774,282 C1774,264 1892,264 1892,282 L1914,340 C1960,350 1990,382 1990,418 C1990,434 1978,446 1962,446 L1764,446 C1750,446 1744,434 1744,420 L1748,366 Z" fill="url(#${p}_shoe)" stroke="#0F172A" stroke-width="6" stroke-linejoin="round"/>
    <path d="M1748,366 L1816,356 L1838,414 L1746,414 Z" fill="#1E293B" stroke="#0F172A" stroke-width="4.5"/>
    <path d="M1746,412 L1988,412 L1984,446 L1752,446 Z" fill="#F59E0B" stroke="#0F172A" stroke-width="5.5" stroke-linejoin="round"/>
    <path d="M1760,430 L1974,430" stroke="#0F172A" stroke-width="4" stroke-dasharray="16 10"/>
    <path d="M1806,336 L1902,336 M1816,314 L1890,314" stroke="#1E293B" stroke-width="8" stroke-linecap="round"/>
    <circle cx="1784" cy="388" r="10" fill="#38BDF8"/>
  </g></g>

  <g id="slot_l_foot"><g transform="translate(1936, 1320) scale(-0.74, 0.74) translate(-1867, -354)">
    <path d="M1774,282 C1774,264 1892,264 1892,282 L1914,340 C1960,350 1990,382 1990,418 C1990,434 1978,446 1962,446 L1764,446 C1750,446 1744,434 1744,420 L1748,366 Z" fill="url(#${p}_shoe)" stroke="#0F172A" stroke-width="6" stroke-linejoin="round"/>
    <path d="M1748,366 L1816,356 L1838,414 L1746,414 Z" fill="#1E293B" stroke="#0F172A" stroke-width="4.5"/>
    <path d="M1746,412 L1988,412 L1984,446 L1752,446 Z" fill="#F59E0B" stroke="#0F172A" stroke-width="5.5" stroke-linejoin="round"/>
    <path d="M1760,430 L1974,430" stroke="#0F172A" stroke-width="4" stroke-dasharray="16 10"/>
    <path d="M1806,336 L1902,336 M1816,314 L1890,314" stroke="#1E293B" stroke-width="8" stroke-linecap="round"/>
    <circle cx="1784" cy="388" r="10" fill="#38BDF8"/>
  </g></g>

  <!-- ==================== BAND 4 (1536..2048): 6-COLUMN HANDS & PROP PALMS ==================== -->
  <g id="slot_hand_open"><g transform="translate(-45, 0)">
    <path d="M169,1624 C169,1586 255,1586 255,1624 L260,1678 C276,1684 296,1702 314,1732 C322,1746 314,1762 300,1760 C284,1756 268,1742 258,1736 L264,1776 L278,1886 C280,1904 258,1908 252,1890 L238,1792 L238,1922 C238,1940 214,1940 212,1922 L206,1794 L192,1906 C188,1924 166,1920 168,1902 L174,1794 L148,1868 C142,1884 122,1876 126,1858 L148,1764 C144,1734 152,1702 162,1680 Z" fill="#FCDAC0"/>
    <path d="M236,1690 C252,1706 258,1738 242,1764 C224,1776 202,1772 184,1760 C206,1760 228,1746 236,1690 Z" fill="#EBB48F" fill-opacity="0.42"/>
    <path d="M169,1624 L162,1680 C152,1702 144,1734 148,1764 L126,1858 C122,1876 142,1884 148,1868 L174,1794 L168,1902 C166,1920 188,1924 192,1906 L206,1794 L212,1922 C214,1940 238,1940 238,1922 L238,1792 L252,1890 C258,1908 280,1904 278,1886 L264,1776 L258,1736 C268,1742 284,1756 300,1760 C314,1762 322,1746 314,1732 C296,1702 276,1684 260,1678 L255,1624" fill="none" stroke="#1E293B" stroke-width="6.5" stroke-linecap="round" stroke-linejoin="round"/>
    <path d="M178,1748 C202,1760 228,1758 246,1742 M254,1732 C240,1724 232,1708 234,1694" fill="none" stroke="#C88D6B" stroke-width="4.5" stroke-linecap="round"/>
  </g></g>

  <g id="slot_l_hand_open"><g transform="translate(719, 0) scale(-1, 1)">
    <path d="M169,1624 C169,1586 255,1586 255,1624 L260,1678 C276,1684 296,1702 314,1732 C322,1746 314,1762 300,1760 C284,1756 268,1742 258,1736 L264,1776 L278,1886 C280,1904 258,1908 252,1890 L238,1792 L238,1922 C238,1940 214,1940 212,1922 L206,1794 L192,1906 C188,1924 166,1920 168,1902 L174,1794 L148,1868 C142,1884 122,1876 126,1858 L148,1764 C144,1734 152,1702 162,1680 Z" fill="#FCDAC0"/>
    <path d="M236,1690 C252,1706 258,1738 242,1764 C224,1776 202,1772 184,1760 C206,1760 228,1746 236,1690 Z" fill="#EBB48F" fill-opacity="0.42"/>
    <path d="M169,1624 L162,1680 C152,1702 144,1734 148,1764 L126,1858 C122,1876 142,1884 148,1868 L174,1794 L168,1902 C166,1920 188,1924 192,1906 L206,1794 L212,1922 C214,1940 238,1940 238,1922 L238,1792 L252,1890 C258,1908 280,1904 278,1886 L264,1776 L258,1736 C268,1742 284,1756 300,1760 C314,1762 322,1746 314,1732 C296,1702 276,1684 260,1678 L255,1624" fill="none" stroke="#1E293B" stroke-width="6.5" stroke-linecap="round" stroke-linejoin="round"/>
    <path d="M178,1748 C202,1760 228,1758 246,1742 M254,1732 C240,1724 232,1708 234,1694" fill="none" stroke="#C88D6B" stroke-width="4.5" stroke-linecap="round"/>
  </g></g>

  <g id="slot_hand_fist"><g transform="translate(237, 0)">
    <path d="M541,1624 C541,1586 627,1586 627,1624 L634,1678 C654,1692 666,1720 662,1758 C658,1796 636,1824 606,1828 C584,1832 560,1830 538,1822 C516,1814 504,1790 506,1756 C508,1720 518,1692 536,1678 Z" fill="#FCDAC0"/>
    <path d="M512,1768 C534,1796 626,1800 656,1766 C650,1806 622,1826 582,1828 C540,1828 514,1806 512,1768 Z" fill="#EBB48F" fill-opacity="0.48"/>
    <path d="M541,1624 L536,1678 C518,1692 508,1720 506,1756 C504,1790 518,1814 538,1818 C544,1828 564,1830 574,1824 C584,1832 606,1832 616,1822 C638,1822 658,1796 662,1758 C666,1720 654,1692 634,1678 L627,1624" fill="none" stroke="#1E293B" stroke-width="6.5" stroke-linecap="round" stroke-linejoin="round"/>
    <path d="M542,1748 L538,1814 M576,1746 L574,1822 M612,1748 L614,1820" fill="none" stroke="#1E293B" stroke-width="5.5" stroke-linecap="round"/>
    <path d="M644,1712 C622,1726 592,1726 566,1736 C552,1742 550,1762 564,1768 C588,1776 624,1768 648,1750" fill="#FCDAC0" stroke="#1E293B" stroke-width="6" stroke-linecap="round" stroke-linejoin="round"/>
    <path d="M566,1770 C590,1778 622,1774 644,1760" fill="none" stroke="#C88D6B" stroke-width="4.5" stroke-linecap="round"/>
  </g></g>

  <g id="slot_hand_point"><g transform="translate(194, 0)">
    <path d="M913,1624 C913,1586 999,1586 999,1624 L1006,1684 C1022,1698 1028,1724 1024,1752 L1018,1776 L1012,1918 C1012,1938 982,1938 980,1918 L978,1804 C968,1816 948,1818 938,1808 C924,1814 904,1808 898,1794 C884,1786 878,1760 886,1726 C892,1702 900,1686 908,1678 Z" fill="#FCDAC0"/>
    <path d="M892,1756 C912,1776 954,1780 976,1768 L976,1804 C956,1816 914,1812 894,1790 Z" fill="#EBB48F" fill-opacity="0.46"/>
    <path d="M913,1624 L908,1678 C900,1686 892,1702 886,1726 C878,1760 886,1786 898,1794 C906,1808 926,1812 938,1806 C948,1816 968,1816 978,1804 L980,1918 C982,1938 1012,1938 1012,1918 L1016,1768 C1026,1748 1026,1704 1006,1684 L999,1624" fill="none" stroke="#1E293B" stroke-width="6.5" stroke-linecap="round" stroke-linejoin="round"/>
    <path d="M914,1738 L912,1798 M944,1736 L942,1804" fill="none" stroke="#1E293B" stroke-width="5.5" stroke-linecap="round"/>
    <path d="M1006,1702 C986,1712 958,1718 942,1734 C934,1744 942,1760 956,1758 C978,1756 998,1744 1014,1732" fill="#FCDAC0" stroke="#1E293B" stroke-width="6" stroke-linecap="round" stroke-linejoin="round"/>
    <path d="M986,1856 L1006,1856" fill="none" stroke="#C88D6B" stroke-width="4" stroke-linecap="round"/>
  </g></g>

  <g id="slot_prop_hand_l"><g transform="translate(136, 0)">
    <path d="M1309,1624 C1309,1586 1395,1586 1395,1624 L1404,1704 L1302,1712 Z" fill="#FCDAC0"/>
    <path d="M1309,1624 L1302,1706 M1395,1624 L1404,1694" fill="none" stroke="#1E293B" stroke-width="6.5" stroke-linecap="round"/>
    <g transform="rotate(-14 1350 1776)">
      <rect x="1234" y="1700" width="234" height="156" rx="18" fill="#0F172A" stroke="#38BDF8" stroke-width="7"/>
      <rect x="1254" y="1718" width="194" height="120" rx="10" fill="url(#${p}_cyanGlow)" fill-opacity="0.88"/>
      <path d="M1276,1754 L1356,1754 M1276,1778 L1392,1778 M1276,1802 L1338,1802" stroke="#FFFFFF" stroke-width="7" stroke-linecap="round" stroke-opacity="0.9"/>
      <circle cx="1414" cy="1798" r="16" fill="none" stroke="#FEF08A" stroke-width="5"/>
    </g>
    <path d="M1302,1688 C1324,1680 1352,1690 1368,1712 C1376,1724 1366,1744 1350,1742 C1330,1740 1308,1726 1296,1712 Z" fill="#FCDAC0" stroke="#1E293B" stroke-width="6" stroke-linejoin="round"/>
    <path d="M1356,1818 C1360,1800 1380,1796 1384,1814 C1386,1828 1374,1842 1362,1840 Z" fill="#FCDAC0" stroke="#1E293B" stroke-width="5.5" stroke-linejoin="round"/>
    <path d="M1384,1810 C1388,1792 1408,1788 1412,1806 C1414,1822 1402,1836 1390,1834 Z" fill="#FCDAC0" stroke="#1E293B" stroke-width="5.5" stroke-linejoin="round"/>
    <path d="M1412,1802 C1416,1786 1434,1784 1438,1800 C1440,1814 1428,1826 1418,1824 Z" fill="#FCDAC0" stroke="#1E293B" stroke-width="5.5" stroke-linejoin="round"/>
  </g></g>

  <g id="slot_prop_hand_r"><g transform="translate(99, 0)">
    <path d="M1707,1624 C1707,1586 1793,1586 1793,1624 L1800,1714 C1800,1762 1704,1762 1702,1714 Z" fill="#FCDAC0"/>
    <path d="M1707,1624 L1702,1706 M1793,1624 L1800,1706" fill="none" stroke="#1E293B" stroke-width="6.5" stroke-linecap="round"/>
    <g transform="rotate(22 1750 1756)">
      <rect x="1598" y="1738" width="306" height="36" rx="16" fill="#1E293B" stroke="#0F172A" stroke-width="6.5"/>
      <rect x="1776" y="1744" width="118" height="24" rx="10" fill="#F59E0B"/>
      <rect x="1796" y="1750" width="84" height="10" rx="5" fill="#FEF08A"/>
      <circle cx="1632" cy="1756" r="10" fill="#38BDF8"/>
    </g>
    <rect x="1700" y="1716" width="24" height="72" rx="11" fill="#FCDAC0" stroke="#1E293B" stroke-width="5.5" transform="rotate(14 1712 1752)"/>
    <rect x="1722" y="1722" width="26" height="76" rx="12" fill="#FCDAC0" stroke="#1E293B" stroke-width="5.5" transform="rotate(14 1735 1760)"/>
    <rect x="1746" y="1728" width="26" height="74" rx="12" fill="#FCDAC0" stroke="#1E293B" stroke-width="5.5" transform="rotate(14 1759 1765)"/>
    <rect x="1770" y="1736" width="24" height="68" rx="11" fill="#FCDAC0" stroke="#1E293B" stroke-width="5.5" transform="rotate(14 1782 1770)"/>
    <path d="M1794,1696 C1770,1706 1742,1712 1720,1724 C1708,1732 1712,1750 1728,1750 C1752,1750 1780,1740 1800,1726 Z" fill="#FCDAC0" stroke="#1E293B" stroke-width="6" stroke-linejoin="round"/>
  </g></g>
</svg>"""
    }
}
