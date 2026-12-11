package com.example.engine

/**
 * Realistic multi-gradient AndroidSVG 1.4 vector artwork builders (Part 2):
 * - Animals & Birds (8 assets)
 * - Temple, Myth & FX (12 assets)
 * - Sacred, Pottery & Nature (14 assets)
 * - Quick Particle Thumbnail Icons (6 assets)
 */
internal object WorldStoryPackSvgPart2 {

    private fun svgWrap(body: String): String =
        """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256" width="256" height="256">$body</svg>"""

    private fun groundShadow(cx: Int = 128, cy: Int = 224, rx: Int = 84, ry: Int = 12): String =
        """<defs><radialGradient id="gsh" cx="50%" cy="50%" r="50%"><stop offset="0%" stop-color="#0B1220" stop-opacity="0.46"/><stop offset="70%" stop-color="#0B1220" stop-opacity="0.18"/><stop offset="100%" stop-color="#0B1220" stop-opacity="0"/></radialGradient></defs><ellipse cx="$cx" cy="$cy" rx="$rx" ry="$ry" fill="url(#gsh)"/>"""

    fun buildSvg(id: String): String? = when (id) {
        // ============================================================
        // ANIMALS & BIRDS (8)
        // ============================================================
        "desi_cow" -> svgWrap(
            groundShadow(128, 224, 90, 12) + """
            <defs>
              <linearGradient id="cowb" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#FFFBEB"/><stop offset="65%" stop-color="#F3E5D0"/><stop offset="100%" stop-color="#D6C0A1"/></linearGradient>
            </defs>
            <rect x="78" y="168" width="14" height="52" rx="5" fill="#D6C0A1" stroke="#4A3728" stroke-width="2.5"/>
            <rect x="158" y="168" width="14" height="52" rx="5" fill="#D6C0A1" stroke="#4A3728" stroke-width="2.5"/>
            <path d="M188,128 Q214,142 208,186" fill="none" stroke="#8C6D46" stroke-width="4" stroke-linecap="round"/>
            <ellipse cx="208" cy="192" rx="5" ry="9" fill="#5C4033"/>
            <path d="M68,136 C68,98 92,82 114,96 C142,96 186,100 194,132 C198,164 176,178 134,178 C86,178 68,166 68,136 Z" fill="url(#cowb)" stroke="#4A3728" stroke-width="3"/>
            <ellipse cx="144" cy="126" rx="22" ry="15" fill="#B47B48" fill-opacity="0.55"/>
            <rect x="92" y="170" width="15" height="54" rx="5" fill="url(#cowb)" stroke="#4A3728" stroke-width="2.5"/>
            <rect x="172" y="170" width="15" height="54" rx="5" fill="url(#cowb)" stroke="#4A3728" stroke-width="2.5"/>
            <ellipse cx="64" cy="108" rx="26" ry="20" fill="url(#cowb)" stroke="#4A3728" stroke-width="3"/>
            <ellipse cx="44" cy="116" rx="13" ry="10" fill="#FBCFE8" stroke="#4A3728" stroke-width="2"/>
            <path d="M62,90 Q54,68 42,74 M74,90 Q86,68 96,76" fill="none" stroke="#78583C" stroke-width="5" stroke-linecap="round"/>
            <circle cx="58" cy="104" r="3.5" fill="#1E293B"/>
            <path d="M72,126 Q86,142 98,128" fill="none" stroke="#EF4444" stroke-width="4"/>
            <circle cx="85" cy="138" r="6" fill="#FACC15" stroke="#78350F" stroke-width="1.5"/>
            """
        )

        "village_dog" -> svgWrap(
            groundShadow(128, 224, 68, 11) + """
            <defs>
              <linearGradient id="dog" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#E5A562"/><stop offset="65%" stop-color="#C67D3B"/><stop offset="100%" stop-color="#8C4F1E"/></linearGradient>
            </defs>
            <path d="M168,178 Q202,158 196,126" fill="none" stroke="#B46934" stroke-width="8" stroke-linecap="round"/>
            <path d="M84,218 C82,166 98,136 134,136 C168,136 178,168 176,218 Z" fill="url(#dog)" stroke="#4A2510" stroke-width="3"/>
            <ellipse cx="114" cy="178" rx="18" ry="28" fill="#FEF3C7" fill-opacity="0.78"/>
            <rect x="96" y="176" width="14" height="44" rx="6" fill="url(#dog)" stroke="#4A2510" stroke-width="2.5"/>
            <rect x="122" y="176" width="14" height="44" rx="6" fill="url(#dog)" stroke="#4A2510" stroke-width="2.5"/>
            <circle cx="108" cy="104" r="30" fill="url(#dog)" stroke="#4A2510" stroke-width="3"/>
            <ellipse cx="82" cy="112" rx="16" ry="11" fill="#FDE68A" stroke="#4A2510" stroke-width="2"/>
            <ellipse cx="70" cy="108" rx="6" ry="5" fill="#1C1917"/>
            <path d="M116,82 C136,80 144,104 134,122 C124,116 118,98 116,82 Z" fill="#8C4F1E" stroke="#4A2510" stroke-width="2.5"/>
            <circle cx="96" cy="98" r="4" fill="#1C1917"/>
            <path d="M88,130 Q108,140 132,130" fill="none" stroke="#EF4444" stroke-width="5" stroke-linecap="round"/>
            """
        )

        "story_bird" -> svgWrap(
            groundShadow(128, 224, 56, 9) + """
            <defs>
              <linearGradient id="brd" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#4ADE80"/><stop offset="55%" stop-color="#16A34A"/><stop offset="100%" stop-color="#14532D"/></linearGradient>
              <linearGradient id="wng" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#FACC15"/><stop offset="100%" stop-color="#059669"/></linearGradient>
            </defs>
            <path d="M44,186 Q128,170 212,186" fill="none" stroke="#78350F" stroke-width="10" stroke-linecap="round"/>
            <path d="M148,154 L208,214 L182,216 L136,164 Z" fill="#15803D" stroke="#052E16" stroke-width="2.5"/>
            <ellipse cx="122" cy="136" rx="44" ry="30" transform="rotate(-24 122 136)" fill="url(#brd)" stroke="#052E16" stroke-width="3"/>
            <ellipse cx="132" cy="140" rx="28" ry="18" transform="rotate(-18 132 140)" fill="url(#wng)" stroke="#052E16" stroke-width="2"/>
            <circle cx="96" cy="94" r="24" fill="url(#brd)" stroke="#052E16" stroke-width="3"/>
            <path d="M74,90 C56,92 54,106 68,112 C72,104 76,98 78,96 Z" fill="#EF4444" stroke="#7F1D1D" stroke-width="2"/>
            <circle cx="90" cy="90" r="5" fill="#FFFFFF"/><circle cx="89" cy="90" r="2.8" fill="#0F172A"/>
            <path d="M108,162 L106,178 M124,162 L126,178" stroke="#D97706" stroke-width="4" stroke-linecap="round"/>
            """
        )

        "elephant" -> svgWrap(
            groundShadow(128, 224, 98, 13) + """
            <defs>
              <linearGradient id="elp" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#94A3B8"/><stop offset="60%" stop-color="#64748B"/><stop offset="100%" stop-color="#475569"/></linearGradient>
              <linearGradient id="jhl" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#DC2626"/><stop offset="100%" stop-color="#991B1B"/></linearGradient>
            </defs>
            <rect x="80" y="164" width="24" height="58" rx="8" fill="#475569" stroke="#1E293B" stroke-width="3"/>
            <rect x="164" y="164" width="24" height="58" rx="8" fill="#475569" stroke="#1E293B" stroke-width="3"/>
            <ellipse cx="144" cy="136" rx="68" ry="48" fill="url(#elp)" stroke="#1E293B" stroke-width="3"/>
            <path d="M102,92 L182,92 L188,154 L96,154 Z" fill="url(#jhl)" stroke="#FACC15" stroke-width="4"/>
            <rect x="94" y="166" width="26" height="58" rx="8" fill="url(#elp)" stroke="#1E293B" stroke-width="3"/>
            <rect x="176" y="166" width="26" height="58" rx="8" fill="url(#elp)" stroke="#1E293B" stroke-width="3"/>
            <circle cx="82" cy="108" r="36" fill="url(#elp)" stroke="#1E293B" stroke-width="3"/>
            <ellipse cx="104" cy="112" rx="22" ry="30" fill="#64748B" stroke="#1E293B" stroke-width="3"/>
            <path d="M56,120 C34,132 28,170 46,184 C56,192 68,180 62,172" fill="none" stroke="#64748B" stroke-width="18" stroke-linecap="round"/>
            <path d="M56,120 C34,132 28,170 46,184 C56,192 68,180 62,172" fill="none" stroke="#1E293B" stroke-width="3" stroke-linecap="round"/>
            <path d="M60,130 Q36,144 30,132" fill="none" stroke="#FEF9C3" stroke-width="7" stroke-linecap="round"/>
            <circle cx="68" cy="102" r="4" fill="#0F172A"/>
            """
        )

        "peacock" -> svgWrap(
            groundShadow(128, 224, 72, 11) + """
            <defs>
              <radialGradient id="pfan" cx="50%" cy="65%" r="55%"><stop offset="0%" stop-color="#10B981"/><stop offset="65%" stop-color="#059669"/><stop offset="100%" stop-color="#064E3B"/></radialGradient>
              <linearGradient id="pblu" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#38BDF8"/><stop offset="50%" stop-color="#1D4ED8"/><stop offset="100%" stop-color="#1E3A8A"/></linearGradient>
            </defs>
            <path d="M40,174 C34,94 76,46 128,46 C180,46 222,94 216,174 Z" fill="url(#pfan)" stroke="#064E3B" stroke-width="3"/>
            <g fill="#FACC15" stroke="#1D4ED8" stroke-width="3">
              <circle cx="72" cy="104" r="9"/><circle cx="100" cy="76" r="9"/><circle cx="128" cy="68" r="9"/>
              <circle cx="156" cy="76" r="9"/><circle cx="184" cy="104" r="9"/><circle cx="62" cy="144" r="8"/><circle cx="194" cy="144" r="8"/>
            </g>
            <ellipse cx="128" cy="168" rx="28" ry="38" fill="url(#pblu)" stroke="#0F172A" stroke-width="3"/>
            <circle cx="128" cy="112" r="16" fill="url(#pblu)" stroke="#0F172A" stroke-width="2.5"/>
            <polygon points="122,114 134,114 128,126" fill="#F59E0B"/>
            <line x1="120" y1="204" x2="116" y2="222" stroke="#D97706" stroke-width="4"/><line x1="136" y1="204" x2="140" y2="222" stroke="#D97706" stroke-width="4"/>
            """
        )

        "village_goat" -> svgWrap(
            groundShadow(128, 224, 72, 11) + """
            <defs>
              <linearGradient id="gt" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#F8FAFC"/><stop offset="100%" stop-color="#CBD5E1"/></linearGradient>
            </defs>
            <rect x="86" y="164" width="11" height="56" rx="4" fill="#94A3B8" stroke="#334155" stroke-width="2"/>
            <rect x="160" y="164" width="11" height="56" rx="4" fill="#94A3B8" stroke="#334155" stroke-width="2"/>
            <ellipse cx="136" cy="144" rx="52" ry="30" fill="url(#gt)" stroke="#334155" stroke-width="3"/>
            <ellipse cx="146" cy="138" rx="20" ry="14" fill="#78350F" fill-opacity="0.72"/>
            <rect x="98" y="166" width="11" height="56" rx="4" fill="url(#gt)" stroke="#334155" stroke-width="2"/>
            <rect x="170" y="166" width="11" height="56" rx="4" fill="url(#gt)" stroke="#334155" stroke-width="2"/>
            <ellipse cx="76" cy="112" rx="22" ry="16" fill="url(#gt)" stroke="#334155" stroke-width="3"/>
            <path d="M74,98 Q84,78 96,84 M66,98 Q72,78 82,82" fill="none" stroke="#78350F" stroke-width="4.5" stroke-linecap="round"/>
            <polygon points="62,124 72,126 66,140" fill="#CBD5E1" stroke="#334155" stroke-width="1.5"/>
            <circle cx="70" cy="108" r="3" fill="#0F172A"/>
            """
        )

        "white_horse" -> svgWrap(
            groundShadow(128, 224, 92, 12) + """
            <defs>
              <linearGradient id="hrs" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#FFFFFF"/><stop offset="65%" stop-color="#E2E8F0"/><stop offset="100%" stop-color="#94A3B8"/></linearGradient>
            </defs>
            <path d="M188,124 Q224,132 220,184" fill="none" stroke="#CBD5E1" stroke-width="12" stroke-linecap="round"/>
            <rect x="82" y="158" width="14" height="62" rx="5" fill="#94A3B8" stroke="#334155" stroke-width="2.5"/>
            <rect x="164" y="158" width="14" height="62" rx="5" fill="#94A3B8" stroke="#334155" stroke-width="2.5"/>
            <ellipse cx="136" cy="138" rx="60" ry="32" fill="url(#hrs)" stroke="#334155" stroke-width="3"/>
            <path d="M108,108 L156,108 L160,148 L104,148 Z" fill="#DC2626" stroke="#FACC15" stroke-width="3"/>
            <path d="M90,132 L74,76 L46,94 L54,112 L78,106 L82,146 Z" fill="url(#hrs)" stroke="#334155" stroke-width="3" stroke-linejoin="round"/>
            <rect x="96" y="160" width="14" height="62" rx="5" fill="url(#hrs)" stroke="#334155" stroke-width="2.5"/>
            <rect x="178" y="160" width="14" height="62" rx="5" fill="url(#hrs)" stroke="#334155" stroke-width="2.5"/>
            <circle cx="64" cy="90" r="3.5" fill="#0F172A"/>
            """
        )

        "monkey" -> svgWrap(
            groundShadow(128, 224, 62, 10) + """
            <defs>
              <linearGradient id="mnk" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#A16207"/><stop offset="100%" stop-color="#5C3415"/></linearGradient>
            </defs>
            <path d="M156,194 C208,194 218,136 186,120 C172,114 166,130 176,138" fill="none" stroke="#78350F" stroke-width="8" stroke-linecap="round"/>
            <ellipse cx="124" cy="170" rx="34" ry="44" fill="url(#mnk)" stroke="#3B1A07" stroke-width="3"/>
            <ellipse cx="124" cy="174" rx="20" ry="28" fill="#FDE68A"/>
            <circle cx="94" cy="100" r="12" fill="#92400E" stroke="#3B1A07" stroke-width="2.5"/>
            <circle cx="154" cy="100" r="12" fill="#92400E" stroke="#3B1A07" stroke-width="2.5"/>
            <circle cx="124" cy="104" r="28" fill="url(#mnk)" stroke="#3B1A07" stroke-width="3"/>
            <ellipse cx="124" cy="112" rx="20" ry="15" fill="#FDE68A"/>
            <circle cx="115" cy="104" r="3.5" fill="#1C1917"/><circle cx="133" cy="104" r="3.5" fill="#1C1917"/>
            <path d="M116,118 Q124,124 132,118" fill="none" stroke="#451A03" stroke-width="2.5" stroke-linecap="round"/>
            """
        )

        // ============================================================
        // TEMPLE, MYTH & FX (12)
        // ============================================================
        "mandir_tower" -> svgWrap(
            groundShadow(128, 228, 86, 12) + """
            <defs>
              <linearGradient id="mnd" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#FDE68A"/><stop offset="45%" stop-color="#F59E0B"/><stop offset="100%" stop-color="#B45309"/></linearGradient>
            </defs>
            <line x1="128" y1="16" x2="128" y2="50" stroke="#92400E" stroke-width="3"/>
            <polygon points="128,18 164,28 128,38" fill="#F97316" stroke="#9A3412" stroke-width="1.5"/>
            <ellipse cx="128" cy="54" rx="18" ry="8" fill="#F59E0B" stroke="#78350F" stroke-width="2"/>
            <path d="M96,158 C98,108 108,74 128,58 C148,74 158,108 160,158 Z" fill="url(#mnd)" stroke="#78350F" stroke-width="3"/>
            <path d="M100,136 L156,136 M104,114 L152,114 M110,92 L146,92" stroke="#92400E" stroke-width="2.5"/>
            <rect x="68" y="158" width="120" height="62" rx="4" fill="url(#mnd)" stroke="#78350F" stroke-width="3"/>
            <path d="M108,220 L108,184 Q128,166 148,184 L148,220 Z" fill="#451A03" stroke="#78350F" stroke-width="2.5"/>
            <rect x="52" y="216" width="152" height="12" rx="3" fill="#B45309" stroke="#5C200C" stroke-width="2.5"/>
            """
        )

        "temple_bell" -> svgWrap(
            """
            <defs>
              <linearGradient id="brs" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#FEF08A"/><stop offset="35%" stop-color="#F59E0B"/><stop offset="75%" stop-color="#B45309"/><stop offset="100%" stop-color="#78350F"/></linearGradient>
            </defs>
            <line x1="128" y1="12" x2="128" y2="74" stroke="#92400E" stroke-width="8" stroke-dasharray="10 6" stroke-linecap="round"/>
            <circle cx="128" cy="78" r="14" fill="url(#brs)" stroke="#451A03" stroke-width="3"/>
            <path d="M94,96 C88,144 74,174 58,194 L198,194 C182,174 168,144 162,96 C158,84 98,84 94,96 Z" fill="url(#brs)" stroke="#451A03" stroke-width="3" stroke-linejoin="round"/>
            <ellipse cx="128" cy="194" rx="70" ry="14" fill="#92400E" stroke="#451A03" stroke-width="3"/>
            <circle cx="128" cy="208" r="13" fill="#FDE047" stroke="#451A03" stroke-width="2.5"/>
            <path d="M84,158 Q128,168 172,158 M90,126 Q128,134 166,126" fill="none" stroke="#FEF9C3" stroke-opacity="0.55" stroke-width="3"/>
            """
        )

        "divine_sword" -> svgWrap(
            """
            <defs>
              <linearGradient id="bld" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#FFFFFF"/><stop offset="45%" stop-color="#CBD5E1"/><stop offset="100%" stop-color="#475569"/></linearGradient>
              <linearGradient id="gld" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#FEF08A"/><stop offset="50%" stop-color="#EAB308"/><stop offset="100%" stop-color="#92400E"/></linearGradient>
            </defs>
            <path d="M128,20 L146,56 L142,166 L114,166 L110,56 Z" fill="url(#bld)" stroke="#1E293B" stroke-width="3" stroke-linejoin="round"/>
            <line x1="128" y1="28" x2="128" y2="162" stroke="#FFFFFF" stroke-width="3"/>
            <path d="M84,166 Q128,154 172,166 L166,178 Q128,170 90,178 Z" fill="url(#gld)" stroke="#713F12" stroke-width="2.5"/>
            <rect x="119" y="174" width="18" height="44" rx="5" fill="#991B1B" stroke="#450A0A" stroke-width="2.5"/>
            <circle cx="128" cy="224" r="13" fill="url(#gld)" stroke="#713F12" stroke-width="2.5"/>
            <circle cx="128" cy="168" r="6" fill="#EF4444" stroke="#FEF08A" stroke-width="1.5"/>
            """
        )

        "royal_throne" -> svgWrap(
            groundShadow(128, 226, 86, 12) + """
            <defs>
              <linearGradient id="thr" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#FEF08A"/><stop offset="45%" stop-color="#F59E0B"/><stop offset="100%" stop-color="#92400E"/></linearGradient>
              <linearGradient id="vlv" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#EF4444"/><stop offset="100%" stop-color="#7F1D1D"/></linearGradient>
            </defs>
            <path d="M72,148 L72,66 Q128,28 184,66 L184,148 Z" fill="url(#thr)" stroke="#713F12" stroke-width="3"/>
            <path d="M86,144 L86,76 Q128,48 170,76 L170,144 Z" fill="url(#vlv)" stroke="#78350F" stroke-width="2.5"/>
            <rect x="64" y="146" width="128" height="32" rx="6" fill="url(#vlv)" stroke="#78350F" stroke-width="3"/>
            <rect x="52" y="132" width="22" height="50" rx="6" fill="url(#thr)" stroke="#713F12" stroke-width="2.5"/>
            <rect x="182" y="132" width="22" height="50" rx="6" fill="url(#thr)" stroke="#713F12" stroke-width="2.5"/>
            <rect x="62" y="178" width="132" height="42" rx="4" fill="url(#thr)" stroke="#713F12" stroke-width="3"/>
            <circle cx="128" cy="52" r="9" fill="#FEF08A" stroke="#78350F" stroke-width="2"/>
            """
        )

        "emotion_icon" -> svgWrap(
            """
            <defs>
              <radialGradient id="emo" cx="50%" cy="50%" r="50%"><stop offset="0%" stop-color="#FEF08A"/><stop offset="70%" stop-color="#F97316"/><stop offset="100%" stop-color="#DC2626"/></radialGradient>
            </defs>
            <polygon points="128,24 152,78 210,56 184,110 232,144 176,162 186,220 128,186 70,220 80,162 24,144 72,110 46,56 104,78" fill="url(#emo)" stroke="#7C2D12" stroke-width="4" stroke-linejoin="round"/>
            <rect x="119" y="76" width="18" height="54" rx="9" fill="#FFFFFF" stroke="#7C2D12" stroke-width="2.5"/>
            <circle cx="128" cy="152" r="11" fill="#FFFFFF" stroke="#7C2D12" stroke-width="2.5"/>
            """
        )

        "divine_halo" -> svgWrap(
            """
            <defs>
              <radialGradient id="hlo" cx="50%" cy="50%" r="50%"><stop offset="0%" stop-color="#FEF9C3" stop-opacity="0.95"/><stop offset="48%" stop-color="#FACC15" stop-opacity="0.72"/><stop offset="80%" stop-color="#F97316" stop-opacity="0.35"/><stop offset="100%" stop-color="#F97316" stop-opacity="0"/></radialGradient>
            </defs>
            <circle cx="128" cy="128" r="112" fill="url(#hlo)"/>
            <circle cx="128" cy="128" r="76" fill="none" stroke="#FDE047" stroke-width="6"/>
            <circle cx="128" cy="128" r="56" fill="none" stroke="#FEF9C3" stroke-width="3" stroke-dasharray="10 8"/>
            <g stroke="#FEF08A" stroke-width="4" stroke-linecap="round">
              <line x1="128" y1="22" x2="128" y2="48"/><line x1="128" y1="208" x2="128" y2="234"/>
              <line x1="22" y1="128" x2="48" y2="128"/><line x1="208" y1="128" x2="234" y2="128"/>
              <line x1="53" y1="53" x2="72" y2="72"/><line x1="184" y1="184" x2="203" y2="203"/>
              <line x1="203" y1="53" x2="184" y2="72"/><line x1="72" y1="184" x2="53" y2="203"/>
            </g>
            """
        )

        "lightning" -> svgWrap(
            """
            <defs>
              <linearGradient id="ltg" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#FFFFFF"/><stop offset="50%" stop-color="#38BDF8"/><stop offset="100%" stop-color="#FDE047"/></linearGradient>
            </defs>
            <polygon points="152,18 76,128 124,128 96,238 188,112 138,112" fill="#38BDF8" fill-opacity="0.32" stroke="#38BDF8" stroke-width="14" stroke-linejoin="round" stroke-opacity="0.35"/>
            <polygon points="152,18 76,128 124,128 96,238 188,112 138,112" fill="url(#ltg)" stroke="#FFFFFF" stroke-width="3" stroke-linejoin="round"/>
            """
        )

        "dust_puff" -> svgWrap(
            """
            <defs>
              <radialGradient id="dst" cx="45%" cy="40%" r="55%"><stop offset="0%" stop-color="#FEF3C7"/><stop offset="65%" stop-color="#E7D3B4"/><stop offset="100%" stop-color="#B09572" stop-opacity="0.72"/></radialGradient>
            </defs>
            <circle cx="84" cy="158" r="36" fill="url(#dst)"/>
            <circle cx="128" cy="134" r="52" fill="url(#dst)"/>
            <circle cx="174" cy="158" r="38" fill="url(#dst)"/>
            <circle cx="152" cy="108" r="28" fill="#FFFBEB" fill-opacity="0.7"/>
            <circle cx="96" cy="120" r="24" fill="#FFFBEB" fill-opacity="0.65"/>
            <circle cx="52" cy="176" r="14" fill="#E7D3B4" fill-opacity="0.75"/>
            <circle cx="206" cy="176" r="12" fill="#E7D3B4" fill-opacity="0.7"/>
            """
        )

        "waterfall" -> svgWrap(
            """
            <defs>
              <linearGradient id="wf" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#E0F2FE"/><stop offset="45%" stop-color="#38BDF8"/><stop offset="100%" stop-color="#0284C7"/></linearGradient>
              <radialGradient id="mst" cx="50%" cy="50%" r="50%"><stop offset="0%" stop-color="#FFFFFF" stop-opacity="0.92"/><stop offset="100%" stop-color="#BAE6FD" stop-opacity="0"/></radialGradient>
            </defs>
            <path d="M36,42 L84,42 L76,216 L24,216 Z" fill="#475569" stroke="#1E293B" stroke-width="3"/>
            <path d="M172,42 L220,42 L232,216 L180,216 Z" fill="#475569" stroke="#1E293B" stroke-width="3"/>
            <path d="M78,42 L178,42 L188,212 L68,212 Z" fill="url(#wf)"/>
            <path d="M98,52 L94,196 M124,48 L124,202 M154,54 L158,196" stroke="#FFFFFF" stroke-opacity="0.72" stroke-width="6" stroke-dasharray="18 12" stroke-linecap="round"/>
            <ellipse cx="128" cy="210" rx="84" ry="26" fill="url(#mst)"/>
            """
        )

        "trishul" -> svgWrap(
            """
            <defs>
              <linearGradient id="trs" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#FEF08A"/><stop offset="50%" stop-color="#F59E0B"/><stop offset="100%" stop-color="#B45309"/></linearGradient>
            </defs>
            <rect x="122" y="34" width="12" height="202" rx="5" fill="url(#trs)" stroke="#713F12" stroke-width="2.5"/>
            <polygon points="128,18 140,48 116,48" fill="url(#trs)" stroke="#713F12" stroke-width="2.5"/>
            <path d="M128,118 C82,118 76,78 86,42 C96,68 100,98 128,98 C156,98 160,68 170,42 C180,78 174,118 128,118 Z" fill="url(#trs)" stroke="#713F12" stroke-width="2.5" stroke-linejoin="round"/>
            <polygon points="110,136 146,136 134,152 146,168 110,168 122,152" fill="#DC2626" stroke="#7F1D1D" stroke-width="2.5"/>
            <path d="M134,152 Q162,164 156,192" fill="none" stroke="#EF4444" stroke-width="4" stroke-linecap="round"/>
            """
        )

        "magic_portal" -> svgWrap(
            """
            <defs>
              <radialGradient id="prt" cx="50%" cy="50%" r="50%"><stop offset="0%" stop-color="#E0E7FF"/><stop offset="35%" stop-color="#818CF8"/><stop offset="72%" stop-color="#4F46E5"/><stop offset="100%" stop-color="#312E81" stop-opacity="0"/></radialGradient>
            </defs>
            <ellipse cx="128" cy="128" rx="84" ry="104" fill="url(#prt)"/>
            <ellipse cx="128" cy="128" rx="68" ry="88" fill="none" stroke="#C084FC" stroke-width="6" stroke-dasharray="16 10"/>
            <ellipse cx="128" cy="128" rx="46" ry="62" fill="none" stroke="#38BDF8" stroke-width="5" stroke-dasharray="12 8"/>
            <circle cx="128" cy="128" r="18" fill="#FFFFFF" fill-opacity="0.85"/>
            """
        )

        "arch_torana" -> svgWrap(
            """
            <path d="M22,68 Q75,134 128,74 Q181,134 234,68" fill="none" stroke="#16A34A" stroke-width="10" stroke-linecap="round"/>
            <g fill="#F97316" stroke="#9A3412" stroke-width="1.5">
              <circle cx="38" cy="84" r="10"/><circle cx="58" cy="100" r="10"/><circle cx="78" cy="106" r="10"/><circle cx="98" cy="98" r="10"/><circle cx="116" cy="84" r="10"/>
              <circle cx="140" cy="84" r="10"/><circle cx="158" cy="98" r="10"/><circle cx="178" cy="106" r="10"/><circle cx="198" cy="100" r="10"/><circle cx="218" cy="84" r="10"/>
            </g>
            <g fill="#FACC15">
              <circle cx="48" cy="92" r="8"/><circle cx="88" cy="104" r="8"/><circle cx="128" cy="76" r="10"/><circle cx="168" cy="104" r="8"/><circle cx="208" cy="92" r="8"/>
            </g>
            <path d="M78,116 L78,142 M128,88 L128,120 M178,116 L178,142" stroke="#EF4444" stroke-width="4" stroke-linecap="round"/>
            """
        )

        // ============================================================
        // SACRED, POTTERY & NATURE (14)
        // ============================================================
        "kalash" -> svgWrap(
            groundShadow(128, 224, 62, 11) + """
            <defs>
              <linearGradient id="kls" x1="0" y1="0" x2="1" y2="0.2"><stop offset="0%" stop-color="#FEF08A"/><stop offset="38%" stop-color="#F59E0B"/><stop offset="78%" stop-color="#C2410C"/><stop offset="100%" stop-color="#7C2D12"/></linearGradient>
              <linearGradient id="coc" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#A16207"/><stop offset="100%" stop-color="#451A03"/></linearGradient>
            </defs>
            <ellipse cx="90" cy="84" rx="22" ry="10" transform="rotate(-32 90 84)" fill="#22C55E" stroke="#14532D" stroke-width="2"/>
            <ellipse cx="166" cy="84" rx="22" ry="10" transform="rotate(32 166 84)" fill="#22C55E" stroke="#14532D" stroke-width="2"/>
            <ellipse cx="106" cy="72" rx="18" ry="9" transform="rotate(-55 106 72)" fill="#16A34A" stroke="#14532D" stroke-width="2"/>
            <ellipse cx="150" cy="72" rx="18" ry="9" transform="rotate(55 150 72)" fill="#16A34A" stroke="#14532D" stroke-width="2"/>
            <ellipse cx="128" cy="72" rx="26" ry="30" fill="url(#coc)" stroke="#291408" stroke-width="3"/>
            <path d="M98,108 L158,108 C178,128 188,166 170,198 C158,218 98,218 86,198 C68,166 78,128 98,108 Z" fill="url(#kls)" stroke="#5C200C" stroke-width="3"/>
            <rect x="94" y="100" width="68" height="12" rx="5" fill="#DC2626" stroke="#7F1D1D" stroke-width="2"/>
            <ellipse cx="110" cy="148" rx="10" ry="22" fill="#FFFFFF" fill-opacity="0.28"/>
            <circle cx="128" cy="162" r="10" fill="#DC2626" stroke="#FEF08A" stroke-width="2.5"/>
            """
        )

        "clay_pot" -> svgWrap(
            groundShadow(128, 224, 68, 11) + """
            <defs>
              <radialGradient id="mtk" cx="35%" cy="35%" r="65%"><stop offset="0%" stop-color="#E79368"/><stop offset="55%" stop-color="#B8532A"/><stop offset="100%" stop-color="#6B2810"/></radialGradient>
            </defs>
            <ellipse cx="128" cy="158" rx="68" ry="62" fill="url(#mtk)" stroke="#4A1D0D" stroke-width="3"/>
            <ellipse cx="128" cy="96" rx="40" ry="12" fill="#9A3F1D" stroke="#4A1D0D" stroke-width="3"/>
            <ellipse cx="128" cy="96" rx="28" ry="7" fill="#3B1508"/>
            <path d="M68,144 Q128,164 188,144" fill="none" stroke="#FEF3C7" stroke-opacity="0.72" stroke-width="3.5" stroke-dasharray="8 6"/>
            <ellipse cx="102" cy="134" rx="12" ry="20" fill="#FFFFFF" fill-opacity="0.18"/>
            """
        )

        "diya_lamp" -> svgWrap(
            groundShadow(128, 218, 72, 11) + """
            <defs>
              <radialGradient id="dglow" cx="50%" cy="45%" r="50%"><stop offset="0%" stop-color="#FEF9C3" stop-opacity="0.95"/><stop offset="48%" stop-color="#FACC15" stop-opacity="0.45"/><stop offset="100%" stop-color="#F97316" stop-opacity="0"/></radialGradient>
              <linearGradient id="dya" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#EA580C"/><stop offset="50%" stop-color="#C2410C"/><stop offset="100%" stop-color="#7C2D12"/></linearGradient>
            </defs>
            <circle cx="128" cy="98" r="76" fill="url(#dglow)"/>
            <path d="M128,44 C146,74 152,100 144,122 C138,136 118,136 112,122 C104,100 110,74 128,44 Z" fill="#F97316"/>
            <path d="M128,68 C138,88 140,104 135,118 C131,126 125,126 121,118 C116,104 118,88 128,68 Z" fill="#FEF08A"/>
            <path d="M46,154 C66,216 190,216 210,154 C172,168 84,168 46,154 Z" fill="url(#dya)" stroke="#4A1D0D" stroke-width="3" stroke-linejoin="round"/>
            <ellipse cx="128" cy="154" rx="82" ry="16" fill="#F59E0B" stroke="#4A1D0D" stroke-width="3"/>
            <path d="M68,180 Q128,198 188,180" fill="none" stroke="#FEF08A" stroke-width="3" stroke-dasharray="6 6"/>
            """
        )

        "temple_dome" -> svgWrap(
            groundShadow(128, 224, 92, 12) + """
            <defs>
              <linearGradient id="dme" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#FEF3C7"/><stop offset="50%" stop-color="#F59E0B"/><stop offset="100%" stop-color="#B45309"/></linearGradient>
            </defs>
            <path d="M52,158 C52,92 88,58 128,44 C168,58 204,92 204,158 Z" fill="url(#dme)" stroke="#78350F" stroke-width="3"/>
            <circle cx="128" cy="36" r="10" fill="#FACC15" stroke="#78350F" stroke-width="2.5"/>
            <line x1="128" y1="16" x2="128" y2="28" stroke="#78350F" stroke-width="3"/>
            <rect x="44" y="158" width="168" height="18" rx="4" fill="#D97706" stroke="#78350F" stroke-width="2.5"/>
            <rect x="58" y="176" width="16" height="44" fill="#E6C29F" stroke="#5C3415" stroke-width="2.5"/>
            <rect x="182" y="176" width="16" height="44" fill="#E6C29F" stroke="#5C3415" stroke-width="2.5"/>
            <rect x="44" y="216" width="168" height="10" rx="3" fill="#B45309"/>
            """
        )

        "stone_pillar" -> svgWrap(
            groundShadow(128, 228, 48, 9) + """
            <defs>
              <linearGradient id="plr" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#F5E6D3"/><stop offset="45%" stop-color="#D4B083"/><stop offset="100%" stop-color="#8C6239"/></linearGradient>
            </defs>
            <rect x="82" y="34" width="92" height="18" rx="4" fill="url(#plr)" stroke="#4A2E1B" stroke-width="3"/>
            <polygon points="90,52 166,52 154,72 102,72" fill="url(#plr)" stroke="#4A2E1B" stroke-width="2.5"/>
            <rect x="104" y="72" width="48" height="128" fill="url(#plr)" stroke="#4A2E1B" stroke-width="3"/>
            <line x1="118" y1="76" x2="118" y2="196" stroke="#7F5539" stroke-width="2.5"/>
            <line x1="138" y1="76" x2="138" y2="196" stroke="#7F5539" stroke-width="2.5"/>
            <rect x="86" y="200" width="84" height="24" rx="4" fill="url(#plr)" stroke="#4A2E1B" stroke-width="3"/>
            """
        )

        "mango_tree" -> svgWrap(
            groundShadow(128, 226, 78, 12) + """
            <defs>
              <linearGradient id="trk" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#9A5B25"/><stop offset="55%" stop-color="#6B3B16"/><stop offset="100%" stop-color="#3E210E"/></linearGradient>
              <radialGradient id="can" cx="40%" cy="32%" r="65%"><stop offset="0%" stop-color="#84CC16"/><stop offset="55%" stop-color="#16A34A"/><stop offset="100%" stop-color="#14532D"/></radialGradient>
            </defs>
            <path d="M110,224 C114,186 114,154 110,126 L146,126 C142,154 144,186 150,224 Z" fill="url(#trk)" stroke="#2D1508" stroke-width="3"/>
            <circle cx="82" cy="112" r="46" fill="#15803D" stroke="#052E16" stroke-width="2.5"/>
            <circle cx="174" cy="112" r="46" fill="#14532D" stroke="#052E16" stroke-width="2.5"/>
            <circle cx="128" cy="84" r="56" fill="url(#can)" stroke="#052E16" stroke-width="2.5"/>
            <circle cx="102" cy="106" r="36" fill="url(#can)"/>
            <circle cx="154" cy="108" r="34" fill="url(#can)"/>
            <ellipse cx="92" cy="118" rx="8" ry="11" fill="#F59E0B" stroke="#9A3412" stroke-width="1.5"/>
            <ellipse cx="136" cy="102" rx="8" ry="11" fill="#FACC15" stroke="#9A3412" stroke-width="1.5"/>
            <ellipse cx="164" cy="122" rx="8" ry="11" fill="#F97316" stroke="#9A3412" stroke-width="1.5"/>
            <ellipse cx="116" cy="72" rx="7" ry="10" fill="#F59E0B" stroke="#9A3412" stroke-width="1.5"/>
            """
        )

        "pine_tree" -> svgWrap(
            groundShadow(128, 226, 66, 11) + """
            <defs>
              <linearGradient id="pn" x1="0" y1="0" x2="1" y2="0.4"><stop offset="0%" stop-color="#22C55E"/><stop offset="55%" stop-color="#15803D"/><stop offset="100%" stop-color="#064E3B"/></linearGradient>
            </defs>
            <rect x="116" y="182" width="24" height="42" fill="#6B3B16" stroke="#2D1508" stroke-width="2.5"/>
            <polygon points="128,98 48,194 208,194" fill="url(#pn)" stroke="#052E16" stroke-width="3" stroke-linejoin="round"/>
            <polygon points="128,60 64,148 192,148" fill="url(#pn)" stroke="#052E16" stroke-width="3" stroke-linejoin="round"/>
            <polygon points="128,24 82,102 174,102" fill="url(#pn)" stroke="#052E16" stroke-width="3" stroke-linejoin="round"/>
            """
        )

        "palm_tree" -> svgWrap(
            groundShadow(112, 226, 56, 10) + """
            <defs>
              <linearGradient id="ptk" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#C88A52"/><stop offset="100%" stop-color="#6B3B16"/></linearGradient>
            </defs>
            <path d="M102,224 C112,172 128,128 144,82 L156,86 C144,132 132,174 126,224 Z" fill="url(#ptk)" stroke="#3B1A07" stroke-width="3"/>
            <path d="M148,84 C112,56 68,62 40,94 C78,86 112,92 146,96 Z" fill="#16A34A" stroke="#052E16" stroke-width="2"/>
            <path d="M148,84 C108,34 68,26 42,46 C82,48 114,66 146,86 Z" fill="#22C55E" stroke="#052E16" stroke-width="2"/>
            <path d="M150,84 C188,52 222,62 236,96 C206,84 176,88 152,94 Z" fill="#15803D" stroke="#052E16" stroke-width="2"/>
            <path d="M150,84 C182,36 216,30 232,52 C198,54 172,68 152,86 Z" fill="#4ADE80" stroke="#052E16" stroke-width="2"/>
            <circle cx="140" cy="96" r="8" fill="#78350F" stroke="#3B1A07" stroke-width="2"/>
            <circle cx="154" cy="98" r="8" fill="#92400E" stroke="#3B1A07" stroke-width="2"/>
            """
        )

        "banyan_tree" -> svgWrap(
            groundShadow(128, 226, 102, 12) + """
            <defs>
              <radialGradient id="bny" cx="42%" cy="35%" r="65%"><stop offset="0%" stop-color="#84CC16"/><stop offset="55%" stop-color="#15803D"/><stop offset="100%" stop-color="#064E3B"/></radialGradient>
            </defs>
            <path d="M104,224 L112,130 L144,130 L152,224 Z" fill="#6B3B16" stroke="#2D1508" stroke-width="3"/>
            <g stroke="#7C4A27" stroke-width="5" stroke-linecap="round">
              <line x1="68" y1="138" x2="64" y2="218"/><line x1="88" y1="140" x2="86" y2="218"/>
              <line x1="168" y1="140" x2="170" y2="218"/><line x1="190" y1="138" x2="194" y2="218"/>
            </g>
            <ellipse cx="128" cy="100" rx="98" ry="52" fill="url(#bny)" stroke="#052E16" stroke-width="3"/>
            <circle cx="72" cy="112" r="36" fill="url(#bny)"/><circle cx="184" cy="112" r="36" fill="url(#bny)"/>
            <circle cx="128" cy="76" r="44" fill="url(#bny)"/>
            """
        )

        "fluffy_cloud" -> svgWrap(
            """
            <defs>
              <linearGradient id="cld" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#FFFFFF"/><stop offset="68%" stop-color="#E2E8F0"/><stop offset="100%" stop-color="#94A3B8"/></linearGradient>
            </defs>
            <path d="M56,166 C34,166 24,148 30,130 C34,114 48,104 66,104 C74,78 98,62 126,64 C156,66 178,86 184,112 C206,112 224,126 226,146 C228,164 212,174 192,174 L60,174 Z" fill="url(#cld)" stroke="#CBD5E1" stroke-width="3"/>
            <ellipse cx="118" cy="96" rx="34" ry="18" fill="#FFFFFF" fill-opacity="0.82"/>
            """
        )

        "mossy_rock" -> svgWrap(
            groundShadow(128, 218, 92, 12) + """
            <defs>
              <linearGradient id="rck" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#CBD5E1"/><stop offset="50%" stop-color="#64748B"/><stop offset="100%" stop-color="#334155"/></linearGradient>
            </defs>
            <polygon points="36,214 54,132 108,96 176,108 218,162 212,214" fill="url(#rck)" stroke="#1E293B" stroke-width="3" stroke-linejoin="round"/>
            <polygon points="108,96 140,148 218,162 176,108" fill="#475569" fill-opacity="0.5"/>
            <path d="M62,134 C84,104 140,98 176,116 C154,132 104,138 62,134 Z" fill="#4D7C0F" stroke="#365314" stroke-width="2"/>
            """
        )

        "vine_arch" -> svgWrap(
            """
            <path d="M36,216 C40,104 80,48 128,48 C176,48 216,104 220,216" fill="none" stroke="#15803D" stroke-width="11" stroke-linecap="round"/>
            <g fill="#22C55E" stroke="#14532D" stroke-width="2">
              <ellipse cx="46" cy="144" rx="16" ry="8" transform="rotate(-30 46 144)"/>
              <ellipse cx="72" cy="84" rx="16" ry="8" transform="rotate(-45 72 84)"/>
              <ellipse cx="128" cy="48" rx="18" ry="9"/>
              <ellipse cx="184" cy="84" rx="16" ry="8" transform="rotate(45 184 84)"/>
              <ellipse cx="210" cy="144" rx="16" ry="8" transform="rotate(30 210 144)"/>
            </g>
            <g fill="#F472B6" stroke="#9D174D" stroke-width="1.5">
              <circle cx="56" cy="112" r="8"/><circle cx="102" cy="56" r="9"/><circle cx="154" cy="56" r="9"/><circle cx="200" cy="112" r="8"/>
            </g>
            """
        )

        "bamboo_grove" -> svgWrap(
            groundShadow(128, 226, 76, 10) + """
            <defs>
              <linearGradient id="bmb2" x1="0" y1="0" x2="1" y2="0"><stop offset="0%" stop-color="#84CC16"/><stop offset="55%" stop-color="#22C55E"/><stop offset="100%" stop-color="#15803D"/></linearGradient>
            </defs>
            <rect x="78" y="36" width="16" height="186" rx="4" fill="url(#bmb2)" stroke="#14532D" stroke-width="2.5"/>
            <rect x="120" y="24" width="18" height="198" rx="4" fill="url(#bmb2)" stroke="#14532D" stroke-width="2.5"/>
            <rect x="164" y="48" width="16" height="174" rx="4" fill="url(#bmb2)" stroke="#14532D" stroke-width="2.5"/>
            <path d="M78,86 L94,86 M78,136 L94,136 M78,184 L94,184 M120,76 L138,76 M120,128 L138,128 M120,180 L138,180 M164,96 L180,96 M164,148 L180,148" stroke="#FEF08A" stroke-width="3"/>
            <ellipse cx="62" cy="76" rx="22" ry="7" transform="rotate(-24 62 76)" fill="#4ADE80"/>
            <ellipse cx="196" cy="84" rx="22" ry="7" transform="rotate(24 196 84)" fill="#4ADE80"/>
            """
        )

        "sunflower_bush" -> svgWrap(
            groundShadow(128, 222, 86, 12) + """
            <defs>
              <radialGradient id="bsh" cx="45%" cy="35%" r="60%"><stop offset="0%" stop-color="#4ADE80"/><stop offset="65%" stop-color="#16A34A"/><stop offset="100%" stop-color="#14532D"/></radialGradient>
            </defs>
            <circle cx="80" cy="176" r="44" fill="url(#bsh)" stroke="#052E16" stroke-width="2.5"/>
            <circle cx="176" cy="176" r="44" fill="url(#bsh)" stroke="#052E16" stroke-width="2.5"/>
            <circle cx="128" cy="150" r="56" fill="url(#bsh)" stroke="#052E16" stroke-width="2.5"/>
            <g><circle cx="88" cy="148" r="14" fill="#FACC15" stroke="#B45309" stroke-width="2"/><circle cx="88" cy="148" r="6" fill="#78350F"/></g>
            <g><circle cx="132" cy="122" r="16" fill="#F97316" stroke="#9A3412" stroke-width="2"/><circle cx="132" cy="122" r="7" fill="#7C2D12"/></g>
            <g><circle cx="170" cy="154" r="14" fill="#F43F5E" stroke="#881337" stroke-width="2"/><circle cx="170" cy="154" r="6" fill="#FDE047"/></g>
            """
        )

        // ============================================================
        // LIVE PARTICLE THUMBNAIL ART (6)
        // ============================================================
        "vfx_rain" -> svgWrap(
            """
            <path d="M56,118 C36,118 28,100 36,84 C44,70 58,64 74,66 C84,42 110,30 136,34 C162,38 180,56 184,78 C206,78 220,92 220,108 C220,122 206,128 190,128 L60,128 Z" fill="#94A3B8" stroke="#475569" stroke-width="3"/>
            <g stroke="#38BDF8" stroke-width="6" stroke-linecap="round">
              <line x1="72" y1="146" x2="58" y2="190"/><line x1="110" y1="152" x2="96" y2="204"/>
              <line x1="150" y1="146" x2="136" y2="194"/><line x1="188" y1="152" x2="174" y2="202"/>
            </g>
            """
        )

        "vfx_petals" -> svgWrap(
            """
            <g fill="#F472B6" stroke="#BE185D" stroke-width="2">
              <ellipse cx="76" cy="76" rx="20" ry="12" transform="rotate(-32 76 76)"/>
              <ellipse cx="168" cy="68" rx="18" ry="11" transform="rotate(28 168 68)"/>
              <ellipse cx="122" cy="128" rx="22" ry="13" transform="rotate(-18 122 128)"/>
              <ellipse cx="184" cy="156" rx="20" ry="11" transform="rotate(40 184 156)"/>
              <ellipse cx="82" cy="186" rx="18" ry="11" transform="rotate(-42 82 186)"/>
            </g>
            """
        )

        "vfx_fireflies" -> svgWrap(
            """
            <defs>
              <radialGradient id="ff" cx="50%" cy="50%" r="50%"><stop offset="0%" stop-color="#FEF9C3"/><stop offset="45%" stop-color="#FACC15" stop-opacity="0.72"/><stop offset="100%" stop-color="#FACC15" stop-opacity="0"/></radialGradient>
            </defs>
            <circle cx="76" cy="84" r="34" fill="url(#ff)"/><circle cx="76" cy="84" r="7" fill="#FEF9C3"/>
            <circle cx="176" cy="96" r="42" fill="url(#ff)"/><circle cx="176" cy="96" r="8" fill="#FEF9C3"/>
            <circle cx="124" cy="168" r="38" fill="url(#ff)"/><circle cx="124" cy="168" r="7" fill="#FEF9C3"/>
            <circle cx="188" cy="188" r="24" fill="url(#ff)"/><circle cx="188" cy="188" r="5" fill="#FEF9C3"/>
            """
        )

        "vfx_snow" -> svgWrap(
            """
            <g stroke="#E0F2FE" stroke-width="6" stroke-linecap="round">
              <line x1="128" y1="42" x2="128" y2="214"/><line x1="42" y1="128" x2="214" y2="128"/>
              <line x1="68" y1="68" x2="188" y2="188"/><line x1="188" y1="68" x2="68" y2="188"/>
            </g>
            <circle cx="128" cy="128" r="18" fill="#38BDF8" stroke="#FFFFFF" stroke-width="4"/>
            <circle cx="64" cy="176" r="8" fill="#E0F2FE"/><circle cx="196" cy="80" r="9" fill="#E0F2FE"/>
            """
        )

        "vfx_leaves" -> svgWrap(
            """
            <g fill="#F97316" stroke="#9A3412" stroke-width="2.5">
              <path d="M54,84 C74,56 106,64 114,96 C88,104 62,102 54,84 Z"/>
              <path d="M150,74 C178,54 204,72 198,104 C172,106 154,94 150,74 Z" fill="#EAB308"/>
              <path d="M98,154 C124,132 156,144 160,178 C132,186 104,174 98,154 Z"/>
              <path d="M168,186 C190,168 214,178 216,204 C194,210 172,202 168,186 Z" fill="#DC2626"/>
            </g>
            """
        )

        "vfx_sparks" -> svgWrap(
            """
            <defs>
              <radialGradient id="sp" cx="50%" cy="50%" r="50%"><stop offset="0%" stop-color="#FEF08A"/><stop offset="55%" stop-color="#FB923C" stop-opacity="0.7"/><stop offset="100%" stop-color="#EA580C" stop-opacity="0"/></radialGradient>
            </defs>
            <circle cx="128" cy="128" r="88" fill="url(#sp)"/>
            <g stroke="#FEF08A" stroke-width="6" stroke-linecap="round">
              <line x1="78" y1="192" x2="102" y2="146"/><line x1="128" y1="204" x2="134" y2="120"/>
              <line x1="176" y1="186" x2="156" y2="134"/><line x1="108" y1="98" x2="96" y2="62"/>
              <line x1="164" y1="92" x2="180" y2="56"/>
            </g>
            """
        )

        else -> null
    }
}
