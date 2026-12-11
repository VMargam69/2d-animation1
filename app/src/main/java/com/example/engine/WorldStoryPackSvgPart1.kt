package com.example.engine

/**
 * Realistic multi-gradient AndroidSVG 1.4 vector artwork builders (Part 1):
 * - Village & Homes (24 assets)
 * - Vehicles & Transport (8 assets)
 *
 * Strictly uses AndroidSVG 1.4 compliant primitives (multi-stop linearGradient / radialGradient,
 * stop-opacity, fill-opacity, rounded strokes, soft radial ground contact shadows — zero <filter>
 * or rgba() so every asset renders crisp at 128px thumbnails AND 4K video export).
 */
internal object WorldStoryPackSvgPart1 {

    private fun svgWrap(body: String): String =
        """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256" width="256" height="256">$body</svg>"""

    private fun groundShadow(cx: Int = 128, cy: Int = 226, rx: Int = 88, ry: Int = 14): String =
        """<defs><radialGradient id="gsh" cx="50%" cy="50%" r="50%"><stop offset="0%" stop-color="#0B1220" stop-opacity="0.46"/><stop offset="70%" stop-color="#0B1220" stop-opacity="0.18"/><stop offset="100%" stop-color="#0B1220" stop-opacity="0"/></radialGradient></defs><ellipse cx="$cx" cy="$cy" rx="$rx" ry="$ry" fill="url(#gsh)"/>"""

    fun buildSvg(id: String): String? = when (id) {
        // ============================================================
        // VILLAGE & HOMES (24)
        // ============================================================
        "village_house" -> svgWrap(
            groundShadow(128, 224, 102, 14) + """
            <defs>
              <linearGradient id="wall" x1="0" y1="0" x2="1" y2="0.4"><stop offset="0%" stop-color="#F7E3C6"/><stop offset="65%" stop-color="#E5C49A"/><stop offset="100%" stop-color="#C89F72"/></linearGradient>
              <linearGradient id="roof" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#D96B38"/><stop offset="55%" stop-color="#B84B24"/><stop offset="100%" stop-color="#7F2E14"/></linearGradient>
              <linearGradient id="door" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#7C4A27"/><stop offset="50%" stop-color="#5B3318"/><stop offset="100%" stop-color="#3E210E"/></linearGradient>
            </defs>
            <rect x="44" y="114" width="168" height="106" rx="4" fill="url(#wall)" stroke="#4A2E1B" stroke-width="3"/>
            <rect x="40" y="206" width="176" height="16" rx="4" fill="#9A7350" stroke="#4A2E1B" stroke-width="2.5"/>
            <rect x="44" y="192" width="168" height="15" fill="#B55432" fill-opacity="0.35"/>
            <polygon points="22,122 128,42 234,122 222,130 128,58 34,130" fill="#5D2612"/>
            <polygon points="26,118 128,36 230,118" fill="url(#roof)" stroke="#4A2010" stroke-width="3" stroke-linejoin="round"/>
            <path d="M52,98 L204,98 M76,78 L180,78 M100,58 L156,58" stroke="#F4A261" stroke-opacity="0.38" stroke-width="2.5"/>
            <path d="M128,36 L128,118 M92,65 L74,118 M164,65 L182,118 M60,92 L48,118 M196,92 L208,118" stroke="#5D2612" stroke-opacity="0.4" stroke-width="2"/>
            <rect x="104" y="142" width="48" height="64" rx="20" fill="url(#door)" stroke="#351C0C" stroke-width="3"/>
            <line x1="128" y1="142" x2="128" y2="206" stroke="#2D1508" stroke-width="2.5"/>
            <circle cx="122" cy="176" r="3" fill="#F5C451"/>
            <circle cx="134" cy="176" r="3" fill="#F5C451"/>
            <rect x="60" y="144" width="30" height="30" rx="4" fill="#3B2416" stroke="#4A2E1B" stroke-width="2.5"/>
            <rect x="64" y="148" width="22" height="22" fill="#FDE68A" fill-opacity="0.72"/>
            <line x1="75" y1="148" x2="75" y2="170" stroke="#4A2E1B" stroke-width="2"/>
            <line x1="64" y1="159" x2="86" y2="159" stroke="#4A2E1B" stroke-width="2"/>
            <rect x="166" y="144" width="30" height="30" rx="4" fill="#3B2416" stroke="#4A2E1B" stroke-width="2.5"/>
            <rect x="170" y="148" width="22" height="22" fill="#FDE68A" fill-opacity="0.72"/>
            <line x1="181" y1="148" x2="181" y2="170" stroke="#4A2E1B" stroke-width="2"/>
            <line x1="170" y1="159" x2="192" y2="159" stroke="#4A2E1B" stroke-width="2"/>
            <ellipse cx="52" cy="204" rx="10" ry="12" fill="#C9643B" stroke="#4A2010" stroke-width="2"/>
            <ellipse cx="52" cy="193" rx="6" ry="3" fill="#7F2E14"/>
            """
        )

        "chai_stall" -> svgWrap(
            groundShadow(128, 224, 98, 13) + """
            <defs>
              <linearGradient id="tin" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#94A3B8"/><stop offset="50%" stop-color="#64748B"/><stop offset="100%" stop-color="#334155"/></linearGradient>
              <linearGradient id="wood" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#C68642"/><stop offset="50%" stop-color="#9A5B25"/><stop offset="100%" stop-color="#6B3B16"/></linearGradient>
              <radialGradient id="glw" cx="50%" cy="50%" r="50%"><stop offset="0%" stop-color="#FEF08A" stop-opacity="0.9"/><stop offset="100%" stop-color="#F59E0B" stop-opacity="0"/></radialGradient>
            </defs>
            <rect x="44" y="88" width="10" height="134" fill="#6B3B16" stroke="#3A1D0A" stroke-width="2"/>
            <rect x="202" y="88" width="10" height="134" fill="#6B3B16" stroke="#3A1D0A" stroke-width="2"/>
            <rect x="46" y="148" width="164" height="72" rx="4" fill="url(#wood)" stroke="#3A1D0A" stroke-width="3"/>
            <rect x="38" y="140" width="180" height="14" rx="4" fill="#DDA15E" stroke="#3A1D0A" stroke-width="2.5"/>
            <line x1="46" y1="176" x2="210" y2="176" stroke="#4E2A10" stroke-width="2"/>
            <line x1="46" y1="198" x2="210" y2="198" stroke="#4E2A10" stroke-width="2"/>
            <polygon points="24,94 42,56 214,56 232,94" fill="url(#tin)" stroke="#1E293B" stroke-width="3" stroke-linejoin="round"/>
            <path d="M56,56 L46,94 M84,56 L78,94 M112,56 L110,94 M144,56 L146,94 M172,56 L178,94 M200,56 L210,94" stroke="#E2E8F0" stroke-opacity="0.35" stroke-width="2"/>
            <rect x="74" y="64" width="108" height="22" rx="4" fill="#FDE047" stroke="#92400E" stroke-width="2"/>
            <text x="128" y="80" text-anchor="middle" font-size="14" font-weight="bold" fill="#7C2D12" font-family="sans-serif">CHAI STALL</text>
            <circle cx="128" cy="108" r="22" fill="url(#glw)"/>
            <line x1="128" y1="94" x2="128" y2="104" stroke="#334155" stroke-width="2"/>
            <circle cx="128" cy="108" r="7" fill="#FEF9C3" stroke="#D97706" stroke-width="1.5"/>
            <ellipse cx="92" cy="130" rx="18" ry="12" fill="#CBD5E1" stroke="#334155" stroke-width="2.5"/>
            <path d="M110,128 Q122,122 118,112" fill="none" stroke="#475569" stroke-width="3.5" stroke-linecap="round"/>
            <path d="M74,126 Q64,126 66,136 Q68,140 76,136" fill="none" stroke="#334155" stroke-width="2.5"/>
            <path d="M88,112 Q84,104 90,98 M96,110 Q100,102 95,96" fill="none" stroke="#FFFFFF" stroke-opacity="0.78" stroke-width="2" stroke-linecap="round"/>
            <polygon points="146,140 150,126 162,126 166,140" fill="#C96A3B" stroke="#5A2810" stroke-width="2"/>
            <polygon points="170,140 174,126 186,126 190,140" fill="#C96A3B" stroke="#5A2810" stroke-width="2"/>
            <rect x="148" y="164" width="44" height="36" rx="4" fill="#FEF3C7" stroke="#78350F" stroke-width="2"/>
            <circle cx="160" cy="182" r="5" fill="#D97706"/><circle cx="172" cy="182" r="5" fill="#B45309"/><circle cx="182" cy="182" r="5" fill="#D97706"/>
            """
        )

        "village_well" -> svgWrap(
            groundShadow(128, 224, 88, 13) + """
            <defs>
              <linearGradient id="stone" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#D6B59C"/><stop offset="50%" stop-color="#B08968"/><stop offset="100%" stop-color="#7F5539"/></linearGradient>
              <linearGradient id="wroof" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#C85A32"/><stop offset="100%" stop-color="#7A2D15"/></linearGradient>
              <linearGradient id="water" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#0EA5E9"/><stop offset="100%" stop-color="#0369A1"/></linearGradient>
            </defs>
            <rect x="64" y="72" width="12" height="90" fill="#7C4A27" stroke="#3B1F0D" stroke-width="2.5"/>
            <rect x="180" y="72" width="12" height="90" fill="#7C4A27" stroke="#3B1F0D" stroke-width="2.5"/>
            <line x1="66" y1="106" x2="190" y2="106" stroke="#4A2510" stroke-width="5"/>
            <circle cx="128" cy="106" r="14" fill="#A16207" stroke="#422006" stroke-width="2.5"/>
            <circle cx="128" cy="106" r="5" fill="#FEF08A"/>
            <line x1="128" y1="120" x2="128" y2="152" stroke="#E5C07B" stroke-width="3"/>
            <polygon points="116,144 140,144 136,164 120,164" fill="#D97706" stroke="#78350F" stroke-width="2"/>
            <polygon points="44,82 128,32 212,82" fill="url(#wroof)" stroke="#4A1D0D" stroke-width="3" stroke-linejoin="round"/>
            <path d="M56,154 L200,154 L194,218 C160,228 96,228 62,218 Z" fill="url(#stone)" stroke="#4A2E1B" stroke-width="3"/>
            <ellipse cx="128" cy="154" rx="72" ry="18" fill="#DDB892" stroke="#4A2E1B" stroke-width="3"/>
            <ellipse cx="128" cy="154" rx="56" ry="12" fill="url(#water)"/>
            <path d="M60,178 Q128,188 196,178 M62,200 Q128,210 194,200" fill="none" stroke="#5C3A21" stroke-width="2.2" stroke-opacity="0.65"/>
            <path d="M96,170 L96,184 M128,184 L128,205 M160,170 L160,184 M104,204 L104,220 M154,204 L154,220" stroke="#5C3A21" stroke-width="2" stroke-opacity="0.55"/>
            """
        )

        "handpump" -> svgWrap(
            groundShadow(128, 224, 72, 12) + """
            <defs>
              <linearGradient id="iron" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#38BDF8"/><stop offset="35%" stop-color="#0284C7"/><stop offset="100%" stop-color="#0C4A6E"/></linearGradient>
              <linearGradient id="slab" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#CBD5E1"/><stop offset="100%" stop-color="#64748B"/></linearGradient>
              <linearGradient id="splash" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#BAE6FD"/><stop offset="100%" stop-color="#0EA5E9"/></linearGradient>
            </defs>
            <polygon points="56,210 200,210 212,226 44,226" fill="url(#slab)" stroke="#334155" stroke-width="2.5"/>
            <ellipse cx="96" cy="216" rx="34" ry="7" fill="url(#splash)" fill-opacity="0.85"/>
            <path d="M126,210 L126,112 L152,112 L152,210 Z" fill="url(#iron)" stroke="#082F49" stroke-width="3"/>
            <rect x="118" y="198" width="42" height="14" rx="3" fill="#0369A1" stroke="#082F49" stroke-width="2.5"/>
            <rect x="120" y="80" width="38" height="36" rx="6" fill="url(#iron)" stroke="#082F49" stroke-width="3"/>
            <path d="M118,78 Q139,62 160,78 Z" fill="#0369A1" stroke="#082F49" stroke-width="2.5"/>
            <path d="M120,126 L88,126 Q78,126 78,138 L92,138 Q92,134 120,134 Z" fill="url(#iron)" stroke="#082F49" stroke-width="2.5"/>
            <path d="M84,138 Q82,175 94,214" fill="none" stroke="url(#splash)" stroke-width="6" stroke-linecap="round"/>
            <circle cx="88" cy="204" r="3" fill="#E0F2FE"/><circle cx="102" cy="208" r="2.5" fill="#E0F2FE"/>
            <path d="M158,96 L216,136" stroke="#1E293B" stroke-width="8" stroke-linecap="round"/>
            <path d="M158,96 L216,136" stroke="#94A3B8" stroke-width="3" stroke-linecap="round"/>
            <circle cx="158" cy="96" r="6" fill="#E2E8F0" stroke="#0F172A" stroke-width="2"/>
            <circle cx="216" cy="136" r="7" fill="#334155" stroke="#0F172A" stroke-width="2"/>
            """
        )

        "charpai" -> svgWrap(
            groundShadow(128, 212, 96, 13) + """
            <defs>
              <linearGradient id="teak" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#B46934"/><stop offset="100%" stop-color="#5E2E10"/></linearGradient>
              <linearGradient id="jute" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#F5DEB3"/><stop offset="55%" stop-color="#D2B48C"/><stop offset="100%" stop-color="#A68255"/></linearGradient>
              <linearGradient id="quilt" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#EF4444"/><stop offset="100%" stop-color="#991B1B"/></linearGradient>
            </defs>
            <rect x="44" y="144" width="12" height="66" rx="4" fill="url(#teak)" stroke="#3B1A07" stroke-width="2.5"/>
            <rect x="200" y="144" width="12" height="66" rx="4" fill="url(#teak)" stroke="#3B1A07" stroke-width="2.5"/>
            <rect x="66" y="130" width="10" height="54" rx="3" fill="#5E2E10" stroke="#3B1A07" stroke-width="2"/>
            <rect x="180" y="130" width="10" height="54" rx="3" fill="#5E2E10" stroke="#3B1A07" stroke-width="2"/>
            <polygon points="34,148 72,114 222,114 188,148" fill="url(#jute)" stroke="#5E2E10" stroke-width="6" stroke-linejoin="round"/>
            <path d="M54,148 L92,114 M76,148 L114,114 M98,148 L136,114 M120,148 L158,114 M142,148 L180,114 M164,148 L202,114" stroke="#8B6538" stroke-width="2" stroke-opacity="0.65"/>
            <path d="M46,138 L198,138 M58,128 L210,128 M68,120 L216,120" stroke="#8B6538" stroke-width="2" stroke-opacity="0.65"/>
            <ellipse cx="182" cy="118" rx="22" ry="12" fill="#FEF3C7" stroke="#92400E" stroke-width="2.5"/>
            <path d="M72,118 L118,118 L104,144 L54,144 Z" fill="url(#quilt)" stroke="#7F1D1D" stroke-width="2"/>
            <path d="M64,132 L110,132" stroke="#FCA5A5" stroke-width="2" stroke-opacity="0.6"/>
            """
        )

        "mitti_chulha" -> svgWrap(
            groundShadow(128, 224, 84, 12) + """
            <defs>
              <linearGradient id="clay" x1="0" y1="0" x2="1" y2="0.4"><stop offset="0%" stop-color="#D4A373"/><stop offset="55%" stop-color="#B07D52"/><stop offset="100%" stop-color="#7F5539"/></linearGradient>
              <radialGradient id="fire" cx="50%" cy="65%" r="55%"><stop offset="0%" stop-color="#FEF08A"/><stop offset="55%" stop-color="#F97316"/><stop offset="100%" stop-color="#B91C1C" stop-opacity="0"/></radialGradient>
              <linearGradient id="pot" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#9A3412"/><stop offset="45%" stop-color="#572613"/><stop offset="100%" stop-color="#1C1917"/></linearGradient>
            </defs>
            <path d="M52,146 L204,146 L216,216 C180,224 76,224 40,216 Z" fill="url(#clay)" stroke="#4A2E1B" stroke-width="3"/>
            <ellipse cx="128" cy="146" rx="76" ry="16" fill="#E6CCB2" stroke="#4A2E1B" stroke-width="3"/>
            <ellipse cx="128" cy="146" rx="44" ry="9" fill="#291A12"/>
            <path d="M92,218 L92,182 Q128,162 164,182 L164,218 Z" fill="#1C1917" stroke="#4A2E1B" stroke-width="2.5"/>
            <ellipse cx="128" cy="202" rx="32" ry="18" fill="url(#fire)"/>
            <rect x="86" y="206" width="54" height="10" rx="4" transform="rotate(-8 113 211)" fill="#78350F" stroke="#3B1A07" stroke-width="2"/>
            <rect x="118" y="208" width="54" height="10" rx="4" transform="rotate(9 145 213)" fill="#92400E" stroke="#3B1A07" stroke-width="2"/>
            <ellipse cx="128" cy="122" rx="46" ry="30" fill="url(#pot)" stroke="#1C1917" stroke-width="3"/>
            <ellipse cx="128" cy="96" rx="34" ry="9" fill="#7C2D12" stroke="#1C1917" stroke-width="2.5"/>
            <path d="M108,82 Q100,66 112,52 M128,78 Q122,60 132,44 M148,82 Q156,66 146,52" fill="none" stroke="#F8FAFC" stroke-opacity="0.72" stroke-width="3.5" stroke-linecap="round"/>
            """
        )

        "campfire" -> svgWrap(
            groundShadow(128, 222, 82, 13) + """
            <defs>
              <radialGradient id="cglow" cx="50%" cy="55%" r="50%"><stop offset="0%" stop-color="#FEF08A" stop-opacity="0.88"/><stop offset="55%" stop-color="#F97316" stop-opacity="0.45"/><stop offset="100%" stop-color="#EA580C" stop-opacity="0"/></radialGradient>
              <linearGradient id="flm1" x1="0" y1="1" x2="0" y2="0"><stop offset="0%" stop-color="#DC2626"/><stop offset="55%" stop-color="#F97316"/><stop offset="100%" stop-color="#FDE047"/></linearGradient>
              <linearGradient id="flm2" x1="0" y1="1" x2="0" y2="0"><stop offset="0%" stop-color="#F59E0B"/><stop offset="100%" stop-color="#FEF9C3"/></linearGradient>
            </defs>
            <circle cx="128" cy="142" r="88" fill="url(#cglow)"/>
            <rect x="64" y="184" width="128" height="20" rx="8" transform="rotate(-14 128 194)" fill="#78350F" stroke="#3B1A07" stroke-width="3"/>
            <rect x="64" y="184" width="128" height="20" rx="8" transform="rotate(14 128 194)" fill="#92400E" stroke="#3B1A07" stroke-width="3"/>
            <ellipse cx="76" cy="212" rx="18" ry="11" fill="#64748B" stroke="#1E293B" stroke-width="2.5"/>
            <ellipse cx="108" cy="218" rx="20" ry="11" fill="#94A3B8" stroke="#1E293B" stroke-width="2.5"/>
            <ellipse cx="146" cy="218" rx="19" ry="11" fill="#64748B" stroke="#1E293B" stroke-width="2.5"/>
            <ellipse cx="178" cy="212" rx="18" ry="11" fill="#475569" stroke="#1E293B" stroke-width="2.5"/>
            <path d="M128,54 C156,96 176,124 166,164 C158,186 98,186 90,164 C80,124 100,96 128,54 Z" fill="url(#flm1)"/>
            <path d="M128,90 C146,120 156,144 148,168 C142,182 114,182 108,168 C100,144 110,120 128,90 Z" fill="url(#flm2)"/>
            <circle cx="96" cy="84" r="3.5" fill="#FDE047"/><circle cx="164" cy="96" r="3" fill="#FDBA74"/><circle cx="136" cy="42" r="2.8" fill="#FEF08A"/>
            """
        )

        "village_arch" -> svgWrap(
            groundShadow(128, 226, 98, 12) + """
            <defs>
              <linearGradient id="sand" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#F6D5A8"/><stop offset="50%" stop-color="#E0A96D"/><stop offset="100%" stop-color="#B0743D"/></linearGradient>
              <linearGradient id="topa" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#EA580C"/><stop offset="100%" stop-color="#9A3412"/></linearGradient>
            </defs>
            <path d="M40,224 L40,78 L216,78 L216,224 L176,224 L176,138 C176,104 80,104 80,138 L80,224 Z" fill="url(#sand)" stroke="#5C3415" stroke-width="3"/>
            <rect x="28" y="64" width="200" height="20" rx="5" fill="url(#topa)" stroke="#5C200C" stroke-width="3"/>
            <path d="M62,64 L128,32 L194,64 Z" fill="url(#sand)" stroke="#5C3415" stroke-width="3" stroke-linejoin="round"/>
            <circle cx="128" cy="28" r="9" fill="#F59E0B" stroke="#78350F" stroke-width="2"/>
            <path d="M80,118 Q128,148 176,118" fill="none" stroke="#F97316" stroke-width="8" stroke-linecap="round"/>
            <path d="M84,120 Q128,146 172,120" fill="none" stroke="#FACC15" stroke-width="4" stroke-dasharray="6 6" stroke-linecap="round"/>
            <rect x="34" y="212" width="52" height="14" rx="3" fill="#9A5B25" stroke="#4A2510" stroke-width="2"/>
            <rect x="170" y="212" width="52" height="14" rx="3" fill="#9A5B25" stroke="#4A2510" stroke-width="2"/>
            """
        )

        "stairs" -> svgWrap(
            groundShadow(128, 224, 98, 12) + """
            <defs>
              <linearGradient id="sttop" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#F3DEC3"/><stop offset="100%" stop-color="#D4B083"/></linearGradient>
              <linearGradient id="stside" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#B08968"/><stop offset="100%" stop-color="#6F4E37"/></linearGradient>
            </defs>
            <polygon points="88,76 168,76 176,94 80,94" fill="url(#sttop)" stroke="#4A2E1B" stroke-width="2.5"/>
            <rect x="80" y="94" width="96" height="16" fill="url(#stside)" stroke="#4A2E1B" stroke-width="2.5"/>
            <polygon points="72,110 184,110 194,130 62,130" fill="url(#sttop)" stroke="#4A2E1B" stroke-width="2.5"/>
            <rect x="62" y="130" width="132" height="18" fill="url(#stside)" stroke="#4A2E1B" stroke-width="2.5"/>
            <polygon points="54,148 202,148 214,170 42,170" fill="url(#sttop)" stroke="#4A2E1B" stroke-width="2.5"/>
            <rect x="42" y="170" width="172" height="20" fill="url(#stside)" stroke="#4A2E1B" stroke-width="2.5"/>
            <polygon points="36,190 220,190 232,212 24,212" fill="url(#sttop)" stroke="#4A2E1B" stroke-width="2.5"/>
            <rect x="24" y="212" width="208" height="14" fill="url(#stside)" stroke="#4A2E1B" stroke-width="2.5"/>
            """
        )

        "pond_water" -> svgWrap(
            """
            <defs>
              <radialGradient id="pnd" cx="45%" cy="42%" r="55%"><stop offset="0%" stop-color="#67E8F9"/><stop offset="52%" stop-color="#0EA5E9"/><stop offset="100%" stop-color="#0369A1"/></radialGradient>
              <linearGradient id="bank" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#84CC16"/><stop offset="100%" stop-color="#3F6212"/></linearGradient>
            </defs>
            <ellipse cx="128" cy="158" rx="112" ry="52" fill="url(#bank)" stroke="#365314" stroke-width="3"/>
            <ellipse cx="128" cy="158" rx="98" ry="42" fill="url(#pnd)" stroke="#075985" stroke-width="2.5"/>
            <path d="M72,150 Q100,144 128,150 M138,168 Q166,162 192,168 M84,174 Q110,170 132,174" fill="none" stroke="#E0F2FE" stroke-opacity="0.72" stroke-width="3" stroke-linecap="round"/>
            <ellipse cx="82" cy="160" rx="18" ry="9" fill="#22C55E" stroke="#14532D" stroke-width="2"/>
            <ellipse cx="174" cy="148" rx="16" ry="8" fill="#16A34A" stroke="#14532D" stroke-width="2"/>
            <path d="M82,154 C74,142 74,132 82,128 C90,132 90,142 82,154 Z" fill="#F472B6" stroke="#9D174D" stroke-width="1.5"/>
            <path d="M82,154 C68,148 64,140 70,134 C78,136 82,146 82,154 Z" fill="#F9A8D4" stroke="#9D174D" stroke-width="1.5"/>
            <path d="M82,154 C96,148 100,140 94,134 C86,136 82,146 82,154 Z" fill="#F9A8D4" stroke="#9D174D" stroke-width="1.5"/>
            <circle cx="82" cy="148" r="4" fill="#FDE047"/>
            <ellipse cx="204" cy="186" rx="18" ry="11" fill="#94A3B8" stroke="#334155" stroke-width="2"/>
            """
        )

        "wooden_fence" -> svgWrap(
            groundShadow(128, 218, 108, 11) + """
            <defs>
              <linearGradient id="fp" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#C88A52"/><stop offset="55%" stop-color="#9A5B25"/><stop offset="100%" stop-color="#603312"/></linearGradient>
            </defs>
            <rect x="20" y="128" width="216" height="16" rx="3" fill="url(#fp)" stroke="#3B1D0A" stroke-width="2.5"/>
            <rect x="20" y="170" width="216" height="16" rx="3" fill="url(#fp)" stroke="#3B1D0A" stroke-width="2.5"/>
            <path d="M36,216 L36,104 L48,92 L60,104 L60,216 Z" fill="url(#fp)" stroke="#3B1D0A" stroke-width="2.5"/>
            <path d="M90,216 L90,104 L102,92 L114,104 L114,216 Z" fill="url(#fp)" stroke="#3B1D0A" stroke-width="2.5"/>
            <path d="M144,216 L144,104 L156,92 L168,104 L168,216 Z" fill="url(#fp)" stroke="#3B1D0A" stroke-width="2.5"/>
            <path d="M198,216 L198,104 L210,92 L222,104 L222,216 Z" fill="url(#fp)" stroke="#3B1D0A" stroke-width="2.5"/>
            <circle cx="48" cy="136" r="2.5" fill="#1E293B"/><circle cx="102" cy="136" r="2.5" fill="#1E293B"/>
            <circle cx="156" cy="136" r="2.5" fill="#1E293B"/><circle cx="210" cy="136" r="2.5" fill="#1E293B"/>
            <path d="M30,218 Q36,202 44,218 M136,218 Q144,200 152,218 M208,218 Q218,202 226,218" fill="#4D7C0F"/>
            """
        )

        "village_road" -> svgWrap(
            """
            <defs>
              <linearGradient id="dirt" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#E6C29F"/><stop offset="50%" stop-color="#C89B6E"/><stop offset="100%" stop-color="#9A6B43"/></linearGradient>
              <linearGradient id="edge" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#84CC16"/><stop offset="100%" stop-color="#3F6212"/></linearGradient>
            </defs>
            <path d="M104,68 C118,118 68,162 20,226 L236,226 C188,168 148,118 152,68 Z" fill="url(#edge)"/>
            <path d="M114,72 C124,120 82,164 42,226 L214,226 C174,166 138,120 142,72 Z" fill="url(#dirt)" stroke="#6F4E37" stroke-width="2.5"/>
            <path d="M128,82 C130,126 112,166 106,218" fill="none" stroke="#F7E3C6" stroke-opacity="0.55" stroke-width="5" stroke-dasharray="12 10" stroke-linecap="round"/>
            <ellipse cx="86" cy="194" rx="10" ry="4" fill="#8C6239" fill-opacity="0.55"/>
            <ellipse cx="164" cy="204" rx="12" ry="5" fill="#8C6239" fill-opacity="0.55"/>
            """
        )

        "cart_wheel" -> svgWrap(
            groundShadow(128, 224, 66, 11) + """
            <defs>
              <linearGradient id="rim" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#D99B5E"/><stop offset="50%" stop-color="#9A5B25"/><stop offset="100%" stop-color="#5C2F0E"/></linearGradient>
            </defs>
            <circle cx="128" cy="128" r="88" fill="none" stroke="#334155" stroke-width="10"/>
            <circle cx="128" cy="128" r="80" fill="none" stroke="url(#rim)" stroke-width="14"/>
            <g stroke="#8B4E1E" stroke-width="7" stroke-linecap="round">
              <line x1="128" y1="52" x2="128" y2="204"/><line x1="52" y1="128" x2="204" y2="128"/>
              <line x1="74" y1="74" x2="182" y2="182"/><line x1="182" y1="74" x2="74" y2="182"/>
              <line x1="90" y1="62" x2="166" y2="194"/><line x1="166" y1="62" x2="90" y2="194"/>
            </g>
            <circle cx="128" cy="128" r="22" fill="url(#rim)" stroke="#3B1A07" stroke-width="3"/>
            <circle cx="128" cy="128" r="9" fill="#F59E0B" stroke="#78350F" stroke-width="2"/>
            """
        )

        "river_boat" -> svgWrap(
            """
            <defs>
              <linearGradient id="hull" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#B46934"/><stop offset="60%" stop-color="#7C3F18"/><stop offset="100%" stop-color="#4A2108"/></linearGradient>
              <linearGradient id="rip" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#38BDF8" stop-opacity="0"/><stop offset="50%" stop-color="#38BDF8" stop-opacity="0.7"/><stop offset="100%" stop-color="#38BDF8" stop-opacity="0"/></linearGradient>
            </defs>
            <ellipse cx="128" cy="198" rx="108" ry="14" fill="url(#rip)"/>
            <path d="M26,142 Q128,162 230,142 L202,190 Q128,204 54,190 Z" fill="url(#hull)" stroke="#3B1A07" stroke-width="3" stroke-linejoin="round"/>
            <path d="M40,158 Q128,176 216,158" fill="none" stroke="#E0A96D" stroke-width="3" stroke-opacity="0.55"/>
            <rect x="86" y="148" width="84" height="10" rx="3" fill="#D4A373" stroke="#4A2108" stroke-width="2"/>
            <path d="M150,150 L204,104" stroke="#A16207" stroke-width="6" stroke-linecap="round"/>
            <ellipse cx="208" cy="100" rx="16" ry="7" transform="rotate(-38 208 100)" fill="#CA8A04" stroke="#422006" stroke-width="2"/>
            <path d="M58,202 Q128,214 198,202" fill="none" stroke="#BAE6FD" stroke-width="3" stroke-linecap="round"/>
            """
        )

        "grass_patch" -> svgWrap(
            """
            <defs>
              <linearGradient id="gr1" x1="0" y1="1" x2="0" y2="0"><stop offset="0%" stop-color="#15803D"/><stop offset="65%" stop-color="#22C55E"/><stop offset="100%" stop-color="#A3E635"/></linearGradient>
              <linearGradient id="gr2" x1="0" y1="1" x2="0" y2="0"><stop offset="0%" stop-color="#14532D"/><stop offset="100%" stop-color="#16A34A"/></linearGradient>
            </defs>
            <path d="M24,218 C20,172 34,132 54,106 C48,144 54,174 62,218 Z" fill="url(#gr2)"/>
            <path d="M58,218 C54,154 78,108 104,84 C92,130 96,172 102,218 Z" fill="url(#gr1)"/>
            <path d="M98,218 C102,150 124,96 142,74 C138,128 142,174 148,218 Z" fill="url(#gr2)"/>
            <path d="M138,218 C148,154 176,108 204,90 C190,136 184,176 188,218 Z" fill="url(#gr1)"/>
            <path d="M180,218 C194,166 216,136 234,118 C222,156 218,184 222,218 Z" fill="url(#gr2)"/>
            <ellipse cx="128" cy="218" rx="108" ry="12" fill="#166534"/>
            <circle cx="88" cy="148" r="6" fill="#FDE047"/><circle cx="176" cy="144" r="6" fill="#F472B6"/><circle cx="136" cy="166" r="5" fill="#FFFFFF"/>
            """
        )

        "lamp_post" -> svgWrap(
            groundShadow(128, 228, 42, 9) + """
            <defs>
              <radialGradient id="lglw" cx="50%" cy="50%" r="50%"><stop offset="0%" stop-color="#FEF9C3" stop-opacity="0.92"/><stop offset="45%" stop-color="#FACC15" stop-opacity="0.45"/><stop offset="100%" stop-color="#F59E0B" stop-opacity="0"/></radialGradient>
              <linearGradient id="pole" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#475569"/><stop offset="45%" stop-color="#1E293B"/><stop offset="100%" stop-color="#0F172A"/></linearGradient>
            </defs>
            <circle cx="128" cy="68" r="58" fill="url(#lglw)"/>
            <rect x="122" y="88" width="12" height="134" fill="url(#pole)"/>
            <path d="M104,226 L116,204 L140,204 L152,226 Z" fill="url(#pole)" stroke="#0F172A" stroke-width="2"/>
            <path d="M106,104 Q128,116 150,104" fill="none" stroke="#334155" stroke-width="4" stroke-linecap="round"/>
            <polygon points="106,52 150,52 142,88 114,88" fill="#FEF08A" stroke="#1E293B" stroke-width="3"/>
            <polygon points="98,52 128,28 158,52" fill="#1E293B"/>
            <circle cx="128" cy="24" r="4.5" fill="#F59E0B"/>
            """
        )

        "signboard" -> svgWrap(
            groundShadow(128, 224, 52, 10) + """
            <defs>
              <linearGradient id="sb" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#DDB892"/><stop offset="100%" stop-color="#9C6644"/></linearGradient>
            </defs>
            <rect x="120" y="48" width="16" height="174" rx="4" fill="#7F5539" stroke="#3B1A07" stroke-width="3"/>
            <polygon points="48,70 198,70 218,88 198,106 48,106" fill="url(#sb)" stroke="#3B1A07" stroke-width="3" stroke-linejoin="round"/>
            <polygon points="208,118 58,118 38,136 58,154 208,154" fill="url(#sb)" stroke="#3B1A07" stroke-width="3" stroke-linejoin="round"/>
            <line x1="66" y1="88" x2="178" y2="88" stroke="#5C3415" stroke-width="4" stroke-linecap="round"/>
            <line x1="78" y1="136" x2="188" y2="136" stroke="#5C3415" stroke-width="4" stroke-linecap="round"/>
            <circle cx="128" cy="80" r="2.5" fill="#1E293B"/><circle cx="128" cy="128" r="2.5" fill="#1E293B"/>
            """
        )

        "haystack" -> svgWrap(
            groundShadow(128, 222, 92, 13) + """
            <defs>
              <linearGradient id="hay" x1="0" y1="0" x2="0.4" y2="1"><stop offset="0%" stop-color="#FDE047"/><stop offset="55%" stop-color="#EAB308"/><stop offset="100%" stop-color="#A16207"/></linearGradient>
            </defs>
            <rect x="124" y="44" width="8" height="174" fill="#78350F"/>
            <path d="M40,218 C44,142 84,74 128,62 C172,74 212,142 216,218 Z" fill="url(#hay)" stroke="#713F12" stroke-width="3"/>
            <path d="M62,196 Q128,208 194,196 M74,166 Q128,178 182,166 M88,134 Q128,144 168,134 M104,104 Q128,112 152,104" fill="none" stroke="#854D0E" stroke-opacity="0.55" stroke-width="3"/>
            <path d="M56,216 L76,174 M198,216 L178,174 M128,216 L128,150" stroke="#FEF08A" stroke-opacity="0.5" stroke-width="2.5"/>
            """
        )

        "school_desk" -> svgWrap(
            groundShadow(128, 220, 92, 12) + """
            <defs>
              <linearGradient id="dsk" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#DDA15E"/><stop offset="100%" stop-color="#8B4E1E"/></linearGradient>
            </defs>
            <rect x="46" y="138" width="12" height="80" fill="#5C2F0E" stroke="#2D1508" stroke-width="2"/>
            <rect x="198" y="138" width="12" height="80" fill="#5C2F0E" stroke="#2D1508" stroke-width="2"/>
            <rect x="52" y="176" width="152" height="12" fill="#7C4A27" stroke="#2D1508" stroke-width="2"/>
            <polygon points="34,138 56,102 200,102 222,138" fill="url(#dsk)" stroke="#3B1A07" stroke-width="3" stroke-linejoin="round"/>
            <rect x="40" y="138" width="176" height="18" rx="3" fill="#9A5B25" stroke="#3B1A07" stroke-width="2.5"/>
            <polygon points="74,128 86,108 134,108 124,128" fill="#F8FAFC" stroke="#334155" stroke-width="2"/>
            <line x1="88" y1="116" x2="124" y2="116" stroke="#38BDF8" stroke-width="2"/>
            <line x1="84" y1="122" x2="118" y2="122" stroke="#94A3B8" stroke-width="1.5"/>
            <circle cx="164" cy="118" r="8" fill="#1D4ED8" stroke="#1E293B" stroke-width="2"/>
            <line x1="168" y1="114" x2="188" y2="92" stroke="#F59E0B" stroke-width="3.5" stroke-linecap="round"/>
            """
        )

        "paddy_field" -> svgWrap(
            """
            <defs>
              <linearGradient id="pdy" x1="0" y1="1" x2="0" y2="0"><stop offset="0%" stop-color="#15803D"/><stop offset="60%" stop-color="#84CC16"/><stop offset="100%" stop-color="#FACC15"/></linearGradient>
            </defs>
            <ellipse cx="128" cy="218" rx="108" ry="14" fill="#3F6212"/>
            <g fill="none" stroke="url(#pdy)" stroke-width="5" stroke-linecap="round">
              <path d="M44,216 Q36,154 24,116"/><path d="M68,216 Q64,146 52,96"/>
              <path d="M94,216 Q96,142 84,86"/><path d="M122,216 Q128,136 118,78"/>
              <path d="M150,216 Q160,142 152,88"/><path d="M178,216 Q190,148 186,98"/>
              <path d="M204,216 Q216,156 218,118"/>
            </g>
            <g fill="#FDE047" stroke="#A16207" stroke-width="1.2">
              <ellipse cx="24" cy="112" rx="6" ry="12" transform="rotate(-24 24 112)"/>
              <ellipse cx="52" cy="92" rx="6" ry="14" transform="rotate(-18 52 92)"/>
              <ellipse cx="84" cy="82" rx="6" ry="14" transform="rotate(-12 84 82)"/>
              <ellipse cx="118" cy="74" rx="6" ry="15" transform="rotate(-8 118 74)"/>
              <ellipse cx="152" cy="84" rx="6" ry="14" transform="rotate(8 152 84)"/>
              <ellipse cx="186" cy="94" rx="6" ry="14" transform="rotate(14 186 94)"/>
              <ellipse cx="218" cy="114" rx="6" ry="12" transform="rotate(20 218 114)"/>
            </g>
            """
        )

        "tulasi_chaura" -> svgWrap(
            groundShadow(128, 226, 66, 11) + """
            <defs>
              <linearGradient id="chra" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#F97316"/><stop offset="50%" stop-color="#DC5B29"/><stop offset="100%" stop-color="#9A3412"/></linearGradient>
              <linearGradient id="tlf" x1="0" y1="1" x2="0" y2="0"><stop offset="0%" stop-color="#166534"/><stop offset="100%" stop-color="#4ADE80"/></linearGradient>
            </defs>
            <rect x="74" y="206" width="108" height="18" rx="3" fill="#CBD5E1" stroke="#475569" stroke-width="2.5"/>
            <polygon points="88,128 168,128 160,206 96,206" fill="url(#chra)" stroke="#5C200C" stroke-width="3"/>
            <rect x="80" y="116" width="96" height="16" rx="4" fill="#FDE68A" stroke="#78350F" stroke-width="2.5"/>
            <path d="M114,156 Q128,144 142,156 L142,184 L114,184 Z" fill="#431407"/>
            <path d="M128,176 C122,168 124,160 128,156 C132,160 134,168 128,176 Z" fill="#FDE047"/>
            <circle cx="104" cy="96" r="18" fill="url(#tlf)" stroke="#14532D" stroke-width="2"/>
            <circle cx="152" cy="96" r="18" fill="url(#tlf)" stroke="#14532D" stroke-width="2"/>
            <circle cx="128" cy="78" r="24" fill="url(#tlf)" stroke="#14532D" stroke-width="2"/>
            <circle cx="128" cy="54" r="7" fill="#A855F7"/>
            """
        )

        "village_bridge" -> svgWrap(
            """
            <defs>
              <linearGradient id="bmb" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#EAB308"/><stop offset="55%" stop-color="#A16207"/><stop offset="100%" stop-color="#713F12"/></linearGradient>
            </defs>
            <path d="M22,196 Q128,136 234,196 L234,214 Q128,156 22,214 Z" fill="url(#bmb)" stroke="#422006" stroke-width="3"/>
            <path d="M26,154 Q128,96 230,154" fill="none" stroke="#CA8A04" stroke-width="7" stroke-linecap="round"/>
            <g stroke="#713F12" stroke-width="6" stroke-linecap="round">
              <line x1="42" y1="146" x2="42" y2="206"/><line x1="84" y1="126" x2="84" y2="184"/>
              <line x1="128" y1="118" x2="128" y2="176"/><line x1="172" y1="126" x2="172" y2="184"/>
              <line x1="214" y1="146" x2="214" y2="206"/>
            </g>
            """
        )

        "market_tent" -> svgWrap(
            groundShadow(128, 224, 100, 12) + """
            <defs>
              <linearGradient id="tbl" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#D4A373"/><stop offset="100%" stop-color="#7F5539"/></linearGradient>
            </defs>
            <rect x="40" y="96" width="9" height="126" fill="#78350F"/><rect x="207" y="96" width="9" height="126" fill="#78350F"/>
            <polygon points="24,102 44,54 212,54 232,102" fill="#EF4444" stroke="#7F1D1D" stroke-width="3"/>
            <polygon points="62,102 74,54 106,54 100,102" fill="#FEF9C3"/>
            <polygon points="150,102 150,54 182,54 194,102" fill="#FEF9C3"/>
            <rect x="36" y="152" width="184" height="66" rx="4" fill="url(#tbl)" stroke="#4A2510" stroke-width="3"/>
            <ellipse cx="82" cy="146" rx="22" ry="12" fill="#F97316" stroke="#7C2D12" stroke-width="2"/>
            <ellipse cx="128" cy="146" rx="22" ry="12" fill="#22C55E" stroke="#14532D" stroke-width="2"/>
            <ellipse cx="174" cy="146" rx="22" ry="12" fill="#EAB308" stroke="#713F12" stroke-width="2"/>
            """
        )

        "panchayat_bench" -> svgWrap(
            groundShadow(128, 222, 96, 12) + """
            <defs>
              <linearGradient id="bnch" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#E2E8F0"/><stop offset="100%" stop-color="#94A3B8"/></linearGradient>
            </defs>
            <rect x="52" y="156" width="22" height="62" rx="4" fill="#64748B" stroke="#1E293B" stroke-width="2.5"/>
            <rect x="182" y="156" width="22" height="62" rx="4" fill="#64748B" stroke="#1E293B" stroke-width="2.5"/>
            <rect x="30" y="142" width="196" height="20" rx="5" fill="url(#bnch)" stroke="#334155" stroke-width="3"/>
            <rect x="42" y="102" width="172" height="24" rx="5" fill="url(#bnch)" stroke="#334155" stroke-width="3"/>
            <rect x="58" y="126" width="10" height="18" fill="#475569"/><rect x="188" y="126" width="10" height="18" fill="#475569"/>
            """
        )

        // ============================================================
        // VEHICLES & TRANSPORT (8)
        // ============================================================
        "bullock_cart" -> svgWrap(
            groundShadow(128, 222, 102, 12) + """
            <defs>
              <linearGradient id="cnp" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#FEF3C7"/><stop offset="65%" stop-color="#E5C07B"/><stop offset="100%" stop-color="#B08968"/></linearGradient>
              <linearGradient id="cbed" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#B46934"/><stop offset="100%" stop-color="#5E2E10"/></linearGradient>
            </defs>
            <line x1="20" y1="158" x2="90" y2="162" stroke="#78350F" stroke-width="7" stroke-linecap="round"/>
            <rect x="20" y="142" width="8" height="32" rx="3" fill="#92400E" stroke="#3B1A07" stroke-width="2"/>
            <path d="M88,150 C88,78 214,78 214,150 Z" fill="url(#cnp)" stroke="#6B4226" stroke-width="3"/>
            <path d="M120,88 L120,150 M152,82 L152,150 M184,88 L184,150" stroke="#A67C52" stroke-width="2.2"/>
            <rect x="78" y="148" width="144" height="24" rx="4" fill="url(#cbed)" stroke="#3B1A07" stroke-width="3"/>
            <circle cx="152" cy="184" r="38" fill="none" stroke="#334155" stroke-width="5"/>
            <circle cx="152" cy="184" r="33" fill="none" stroke="#9A5B25" stroke-width="7"/>
            <g stroke="#7C3F18" stroke-width="4"><line x1="152" y1="152" x2="152" y2="216"/><line x1="120" y1="184" x2="184" y2="184"/><line x1="129" y1="161" x2="175" y2="207"/><line x1="175" y1="161" x2="129" y2="207"/></g>
            <circle cx="152" cy="184" r="9" fill="#F59E0B" stroke="#422006" stroke-width="2"/>
            """
        )

        "auto_rickshaw" -> svgWrap(
            groundShadow(128, 220, 96, 12) + """
            <defs>
              <linearGradient id="agreen" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#22C55E"/><stop offset="60%" stop-color="#15803D"/><stop offset="100%" stop-color="#14532D"/></linearGradient>
              <linearGradient id="ayel" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#FEF08A"/><stop offset="55%" stop-color="#FACC15"/><stop offset="100%" stop-color="#CA8A04"/></linearGradient>
              <linearGradient id="glass" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#E0F2FE"/><stop offset="100%" stop-color="#38BDF8"/></linearGradient>
            </defs>
            <path d="M58,128 C64,84 96,74 176,76 C204,76 218,92 220,128 Z" fill="url(#ayel)" stroke="#422006" stroke-width="3"/>
            <path d="M40,162 L62,126 L220,126 L220,188 L42,188 Z" fill="url(#agreen)" stroke="#052E16" stroke-width="3" stroke-linejoin="round"/>
            <rect x="44" y="156" width="174" height="10" fill="#FACC15"/>
            <polygon points="62,126 78,90 112,90 104,126" fill="url(#glass)" stroke="#1E293B" stroke-width="2.5"/>
            <rect x="116" y="92" width="60" height="36" rx="4" fill="#1E293B" fill-opacity="0.82"/>
            <rect x="122" y="114" width="46" height="14" rx="4" fill="#7C2D12"/>
            <circle cx="44" cy="144" r="9" fill="#FEF9C3" stroke="#78350F" stroke-width="2.5"/>
            <circle cx="68" cy="196" r="22" fill="#1E293B" stroke="#0F172A" stroke-width="3"/><circle cx="68" cy="196" r="10" fill="#CBD5E1"/>
            <circle cx="192" cy="196" r="22" fill="#1E293B" stroke="#0F172A" stroke-width="3"/><circle cx="192" cy="196" r="10" fill="#CBD5E1"/>
            """
        )

        "tractor" -> svgWrap(
            groundShadow(128, 222, 102, 12) + """
            <defs>
              <linearGradient id="tred" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#EF4444"/><stop offset="60%" stop-color="#DC2626"/><stop offset="100%" stop-color="#991B1B"/></linearGradient>
            </defs>
            <rect x="64" y="64" width="10" height="58" rx="3" fill="#475569" stroke="#0F172A" stroke-width="2"/>
            <path d="M36,118 L142,118 L148,168 L36,168 Z" fill="url(#tred)" stroke="#450A0A" stroke-width="3"/>
            <rect x="52" y="132" width="66" height="10" rx="3" fill="#FEF08A" stroke="#7F1D1D" stroke-width="1.5"/>
            <path d="M138,118 L156,92 L200,92 L210,148 L138,148 Z" fill="#1E293B" fill-opacity="0.18" stroke="#450A0A" stroke-width="3"/>
            <rect x="152" y="138" width="54" height="14" rx="4" fill="#B91C1C" stroke="#450A0A" stroke-width="2.5"/>
            <circle cx="40" cy="130" r="8" fill="#FEF08A" stroke="#78350F" stroke-width="2"/>
            <circle cx="68" cy="194" r="24" fill="#1E293B" stroke="#0F172A" stroke-width="3"/><circle cx="68" cy="194" r="11" fill="#FACC15"/>
            <circle cx="176" cy="178" r="42" fill="#1E293B" stroke="#0F172A" stroke-width="4"/><circle cx="176" cy="178" r="22" fill="#FACC15" stroke="#713F12" stroke-width="3"/><circle cx="176" cy="178" r="8" fill="#B91C1C"/>
            """
        )

        "bicycle" -> svgWrap(
            groundShadow(128, 218, 96, 10) + """
            <circle cx="64" cy="172" r="42" fill="none" stroke="#1E293B" stroke-width="8"/>
            <circle cx="64" cy="172" r="35" fill="none" stroke="#CBD5E1" stroke-width="2"/>
            <circle cx="192" cy="172" r="42" fill="none" stroke="#1E293B" stroke-width="8"/>
            <circle cx="192" cy="172" r="35" fill="none" stroke="#CBD5E1" stroke-width="2"/>
            <g stroke="#94A3B8" stroke-width="1.8">
              <line x1="64" y1="136" x2="64" y2="208"/><line x1="28" y1="172" x2="100" y2="172"/>
              <line x1="192" y1="136" x2="192" y2="208"/><line x1="156" y1="172" x2="228" y2="172"/>
            </g>
            <path d="M64,172 L114,172 L162,114 L98,114 Z" fill="none" stroke="#0284C7" stroke-width="6" stroke-linejoin="round"/>
            <line x1="192" y1="172" x2="156" y2="96" stroke="#0284C7" stroke-width="6" stroke-linecap="round"/>
            <line x1="114" y1="172" x2="94" y2="102" stroke="#0284C7" stroke-width="6" stroke-linecap="round"/>
            <path d="M142,96 L176,94" stroke="#CBD5E1" stroke-width="6" stroke-linecap="round"/>
            <ellipse cx="94" cy="100" rx="18" ry="6" fill="#78350F" stroke="#3B1A07" stroke-width="2"/>
            <circle cx="114" cy="172" r="11" fill="#475569" stroke="#0F172A" stroke-width="2.5"/>
            """
        )

        "village_jeep" -> svgWrap(
            groundShadow(128, 220, 102, 12) + """
            <defs>
              <linearGradient id="jbody" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#3B82F6"/><stop offset="60%" stop-color="#1D4ED8"/><stop offset="100%" stop-color="#1E3A8A"/></linearGradient>
              <linearGradient id="jtop" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#E2D5B8"/><stop offset="100%" stop-color="#A89370"/></linearGradient>
            </defs>
            <path d="M84,82 L212,82 L218,128 L84,128 Z" fill="url(#jtop)" stroke="#4A3B28" stroke-width="3"/>
            <rect x="30" y="128" width="194" height="58" rx="8" fill="url(#jbody)" stroke="#0F172A" stroke-width="3"/>
            <rect x="96" y="92" width="48" height="36" rx="4" fill="#BAE6FD" stroke="#1E293B" stroke-width="2.5"/>
            <rect x="154" y="92" width="48" height="36" rx="4" fill="#BAE6FD" stroke="#1E293B" stroke-width="2.5"/>
            <rect x="218" y="132" width="14" height="44" rx="5" fill="#1E293B"/>
            <circle cx="34" cy="144" r="9" fill="#FEF08A" stroke="#78350F" stroke-width="2"/>
            <circle cx="72" cy="192" r="26" fill="#1E293B" stroke="#0F172A" stroke-width="3.5"/><circle cx="72" cy="192" r="12" fill="#CBD5E1"/>
            <circle cx="182" cy="192" r="26" fill="#1E293B" stroke="#0F172A" stroke-width="3.5"/><circle cx="182" cy="192" r="12" fill="#CBD5E1"/>
            """
        )

        "scooter" -> svgWrap(
            groundShadow(128, 218, 86, 11) + """
            <defs>
              <linearGradient id="sct" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#5EEAD4"/><stop offset="60%" stop-color="#14B8A6"/><stop offset="100%" stop-color="#0F766E"/></linearGradient>
            </defs>
            <path d="M62,192 C58,154 78,136 122,140 L146,164 L168,164 L172,102 L188,102 L188,176 L142,192 Z" fill="url(#sct)" stroke="#115E59" stroke-width="3" stroke-linejoin="round"/>
            <ellipse cx="104" cy="134" rx="34" ry="12" fill="#451A03" stroke="#1C1917" stroke-width="2.5"/>
            <circle cx="190" cy="100" r="11" fill="#FEF08A" stroke="#115E59" stroke-width="2.5"/>
            <circle cx="74" cy="192" r="22" fill="#1E293B" stroke="#0F172A" stroke-width="3"/><circle cx="74" cy="192" r="9" fill="#E2E8F0"/>
            <circle cx="184" cy="192" r="22" fill="#1E293B" stroke="#0F172A" stroke-width="3"/><circle cx="184" cy="192" r="9" fill="#E2E8F0"/>
            """
        )

        "train_engine" -> svgWrap(
            groundShadow(128, 222, 108, 11) + """
            <defs>
              <linearGradient id="trn" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#2563EB"/><stop offset="65%" stop-color="#1E40AF"/><stop offset="100%" stop-color="#1E3A8A"/></linearGradient>
            </defs>
            <path d="M36,192 L46,94 C50,82 64,76 82,76 L218,76 L224,192 Z" fill="url(#trn)" stroke="#0F172A" stroke-width="3" stroke-linejoin="round"/>
            <rect x="42" y="138" width="180" height="16" fill="#FACC15"/>
            <rect x="40" y="154" width="182" height="8" fill="#EF4444"/>
            <rect x="64" y="92" width="44" height="34" rx="4" fill="#BAE6FD" stroke="#0F172A" stroke-width="2.5"/>
            <rect x="122" y="92" width="38" height="34" rx="4" fill="#BAE6FD" stroke="#0F172A" stroke-width="2.5"/>
            <rect x="174" y="92" width="36" height="34" rx="4" fill="#BAE6FD" stroke="#0F172A" stroke-width="2.5"/>
            <circle cx="52" cy="126" r="8" fill="#FEF9C3"/>
            <circle cx="74" cy="202" r="18" fill="#334155" stroke="#0F172A" stroke-width="3"/>
            <circle cx="128" cy="202" r="18" fill="#334155" stroke="#0F172A" stroke-width="3"/>
            <circle cx="182" cy="202" r="18" fill="#334155" stroke="#0F172A" stroke-width="3"/>
            """
        )

        "wooden_thela" -> svgWrap(
            groundShadow(128, 222, 98, 11) + """
            <defs>
              <linearGradient id="thl" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#D4A373"/><stop offset="100%" stop-color="#8B5A2B"/></linearGradient>
            </defs>
            <ellipse cx="86" cy="134" rx="26" ry="18" fill="#F97316" stroke="#7C2D12" stroke-width="2"/>
            <ellipse cx="132" cy="130" rx="28" ry="20" fill="#22C55E" stroke="#14532D" stroke-width="2"/>
            <ellipse cx="176" cy="134" rx="24" ry="18" fill="#EF4444" stroke="#7F1D1D" stroke-width="2"/>
            <rect x="44" y="142" width="168" height="24" rx="4" fill="url(#thl)" stroke="#3B1A07" stroke-width="3"/>
            <line x1="212" y1="148" x2="236" y2="132" stroke="#5C2F0E" stroke-width="7" stroke-linecap="round"/>
            <circle cx="78" cy="192" r="24" fill="none" stroke="#334155" stroke-width="6"/><circle cx="78" cy="192" r="19" fill="none" stroke="#9A5B25" stroke-width="4"/>
            <circle cx="178" cy="192" r="24" fill="none" stroke="#334155" stroke-width="6"/><circle cx="178" cy="192" r="19" fill="none" stroke="#9A5B25" stroke-width="4"/>
            """
        )

        else -> null
    }
}
