package com.example.game.model

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.ArcticCobalt
import com.example.ui.theme.CrimsonRuby
import com.example.ui.theme.EmeraldJade
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SolarGold
import com.example.ui.theme.ToxicLime
import com.example.ui.theme.UltravioletPulse

data class SnakeSkin(
    val id: String,
    val displayName: String,
    val primaryColor: Color,
    val secondaryColor: Color,
    val coreColor: Color,
    val glowColor: Color,
    val priceSparks: Int = 0,
    val isStarter: Boolean = false,
)

object SnakeSkins {
    val CYBER_CYAN = SnakeSkin(
        id = "cyber_cyan",
        displayName = "سيان سيبراني",
        primaryColor = NeonCyan,
        secondaryColor = Color(0xFF00D4FF),
        coreColor = Color(0xFF7CFFEE),
        glowColor = Color(0xFF00E5C3),
        priceSparks = 0,
        isStarter = true,
    )

    val PLASMA_MAGENTA = SnakeSkin(
        id = "plasma_magenta",
        displayName = "ماجنتا بلازمي",
        primaryColor = PlasmaMagenta,
        secondaryColor = Color(0xFFD946EF),
        coreColor = Color(0xFFFF85C2),
        glowColor = Color(0xFFFF1F7A),
        priceSparks = 120,
    )

    val TOXIC_LIME = SnakeSkin(
        id = "toxic_lime",
        displayName = "نيون أخضر",
        primaryColor = ToxicLime,
        secondaryColor = Color(0xFFE2FF32),
        coreColor = Color(0xFFE6FF75),
        glowColor = Color(0xFFA8F000),
        priceSparks = 160,
    )

    val SOLAR_GOLD = SnakeSkin(
        id = "solar_gold",
        displayName = "ذهبي شمسي",
        primaryColor = SolarGold,
        secondaryColor = Color(0xFFFFE047),
        coreColor = Color(0xFFFFF08A),
        glowColor = Color(0xFFFFA800),
        priceSparks = 220,
    )

    val ULTRAVIOLET = SnakeSkin(
        id = "ultraviolet",
        displayName = "بنفسجي فائق",
        primaryColor = UltravioletPulse,
        secondaryColor = Color(0xFFC084FC),
        coreColor = Color(0xFFD8B4FE),
        glowColor = Color(0xFF8B46E5),
        priceSparks = 260,
    )

    val CRIMSON_OVERDRIVE = SnakeSkin(
        id = "crimson_overdrive",
        displayName = "قرمزي فائق",
        primaryColor = CrimsonRuby,
        secondaryColor = Color(0xFFFF5277),
        coreColor = Color(0xFFFF8FA3),
        glowColor = Color(0xFFFF1E4A),
        priceSparks = 320,
    )

    val ARCTIC_PRISM = SnakeSkin(
        id = "arctic_prism",
        displayName = "منشور قطبي",
        primaryColor = ArcticCobalt,
        secondaryColor = Color(0xFF60A5FA),
        coreColor = Color(0xFF93C5FD),
        glowColor = Color(0xFF2563EB),
        priceSparks = 380,
    )

    val EMERALD_MATRIX = SnakeSkin(
        id = "emerald_matrix",
        displayName = "مصفوفة زمردية",
        primaryColor = EmeraldJade,
        secondaryColor = Color(0xFF10B981),
        coreColor = Color(0xFF6EE7B7),
        glowColor = Color(0xFF00B84D),
        priceSparks = 450,
    )

    val all: List<SnakeSkin> = listOf(
        CYBER_CYAN,
        PLASMA_MAGENTA,
        TOXIC_LIME,
        SOLAR_GOLD,
        ULTRAVIOLET,
        CRIMSON_OVERDRIVE,
        ARCTIC_PRISM,
        EMERALD_MATRIX,
    )

    fun byId(id: String): SnakeSkin = all.firstOrNull { it.id == id } ?: CYBER_CYAN
}
