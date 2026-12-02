package com.example.data

import androidx.compose.ui.graphics.Color

data class CueStickItem(
    val id: String,
    val nameUz: String,
    val descriptionUz: String,
    val price: Int,
    val powerMultiplier: Float,
    val aimLengthBonus: Float,
    val shaftColorHex: Int,
    val buttColorHex: Int,
    val accentColorHex: Int
)

data class BallThemeItem(
    val id: String,
    val nameUz: String,
    val descriptionUz: String,
    val price: Int,
    val cueBallHex: Int,
    val eightBallHex: Int,
    /** 7 colors corresponding to balls 1..7 and striped 9..15 */
    val groupColorsHex: List<Int>
)

data class TableThemeItem(
    val id: String,
    val nameUz: String,
    val descriptionUz: String,
    val price: Int,
    val feltMainHex: Int,
    val feltCushionHex: Int,
    val woodFrameHex: Int,
    val metalTrimHex: Int
)

enum class BotDifficulty(val labelUz: String, val errorDeg: Float) {
    OSON("Oson", 6.5f),
    ORTA("Oʻrta", 2.8f),
    QIYIN("Qiyin", 0.7f)
}

enum class AimAssistLevel(val labelUz: String, val lengthFactor: Float) {
    QISQA("Qisqa", 0.45f),
    ORTA("Oʻrta", 0.8f),
    UZUN("Uzun", 1.25f)
}

object ShopCatalog {
    val cues = listOf(
        CueStickItem(
            id = "maple_classic",
            nameUz = "Klassik Chinor",
            descriptionUz = "Muvozanatli tabiiy chinor tayoqchasi",
            price = 0,
            powerMultiplier = 1.0f,
            aimLengthBonus = 0.0f,
            shaftColorHex = 0xFFE5C49F.toInt(),
            buttColorHex = 0xFF5C2C18.toInt(),
            accentColorHex = 0xFFD4AF37.toInt()
        ),
        CueStickItem(
            id = "ebony_carbon",
            nameUz = "Qora Karbon",
            descriptionUz = "Yengil va mustahkam karbon tola (+8% kuch)",
            price = 350,
            powerMultiplier = 1.08f,
            aimLengthBonus = 0.15f,
            shaftColorHex = 0xFF262A2E.toInt(),
            buttColorHex = 0xFF101315.toInt(),
            accentColorHex = 0xFF38BDF8.toInt()
        ),
        CueStickItem(
            id = "mahogany_pro",
            nameUz = "Mahogon Master",
            descriptionUz = "Turnir darajasidagi naqshli tayoq (+12% kuch)",
            price = 600,
            powerMultiplier = 1.12f,
            aimLengthBonus = 0.28f,
            shaftColorHex = 0xFFF2D7B4.toInt(),
            buttColorHex = 0xFF7B241C.toInt(),
            accentColorHex = 0xFFF4D03F.toInt()
        ),
        CueStickItem(
            id = "dragon_flame",
            nameUz = "Olovli Ajdar",
            descriptionUz = "Kuchli zarbalar uchun maxsus lak (+18% kuch)",
            price = 950,
            powerMultiplier = 1.18f,
            aimLengthBonus = 0.40f,
            shaftColorHex = 0xFFFBE5C8.toInt(),
            buttColorHex = 0xFF991B1B.toInt(),
            accentColorHex = 0xFFF97316.toInt()
        ),
        CueStickItem(
            id = "royal_platinum",
            nameUz = "Platina Qirol",
            descriptionUz = "Maksimal aniqlik va zarba kuchi (+25% kuch)",
            price = 1500,
            powerMultiplier = 1.25f,
            aimLengthBonus = 0.55f,
            shaftColorHex = 0xFFE2E8F0.toInt(),
            buttColorHex = 0xFF064E3B.toInt(),
            accentColorHex = 0xFFFDE047.toInt()
        )
    )

    val ballThemes = listOf(
        BallThemeItem(
            id = "classic",
            nameUz = "Klassik Turnir",
            descriptionUz = "Anʼanaviy yorqin professional toʻplar",
            price = 0,
            cueBallHex = 0xFFF7F4EB.toInt(),
            eightBallHex = 0xFF141414.toInt(),
            groupColorsHex = listOf(
                0xFFF5B800.toInt(), // 1, 9 Yellow
                0xFF155EEF.toInt(), // 2, 10 Blue
                0xFFE11D48.toInt(), // 3, 11 Red
                0xFF7C3AED.toInt(), // 4, 12 Purple
                0xFFEA580C.toInt(), // 5, 13 Orange
                0xFF15803D.toInt(), // 6, 14 Green
                0xFF881337.toInt()  // 7, 15 Maroon
            )
        ),
        BallThemeItem(
            id = "neon",
            nameUz = "Neon Kiber",
            descriptionUz = "Yorqin kiberpunk ranglardagi toʻplar",
            price = 400,
            cueBallHex = 0xFFE0F2FE.toInt(),
            eightBallHex = 0xFF090D16.toInt(),
            groupColorsHex = listOf(
                0xFFFDE047.toInt(),
                0xFF06B6D4.toInt(),
                0xFFEC4899.toInt(),
                0xFFA855F7.toInt(),
                0xFFFB923C.toInt(),
                0xFF22C55E.toInt(),
                0xFFF43F5E.toInt()
            )
        ),
        BallThemeItem(
            id = "emerald_gem",
            nameUz = "Zumrad & Yoqut",
            descriptionUz = "Qimmatbaho toshlar jilosidagi toʻplar",
            price = 600,
            cueBallHex = 0xFFFDFBF7.toInt(),
            eightBallHex = 0xFF111827.toInt(),
            groupColorsHex = listOf(
                0xFFFBBF24.toInt(),
                0xFF0284C7.toInt(),
                0xFFDC2626.toInt(),
                0xFF9333EA.toInt(),
                0xFFD97706.toInt(),
                0xFF059669.toInt(),
                0xFFBE185D.toInt()
            )
        ),
        BallThemeItem(
            id = "royal_gold",
            nameUz = "Oltin Sadaf",
            descriptionUz = "Oltin, bronza va sadaf hashamatli toʻplami",
            price = 750,
            cueBallHex = 0xFFFFFBEB.toInt(),
            eightBallHex = 0xFF1C1917.toInt(),
            groupColorsHex = listOf(
                0xFFEAB308.toInt(),
                0xFF38BDF8.toInt(),
                0xFFB45309.toInt(),
                0xFFC084FC.toInt(),
                0xFFF59E0B.toInt(),
                0xFF34D399.toInt(),
                0xFFE11D48.toInt()
            )
        ),
        BallThemeItem(
            id = "crimson_fire",
            nameUz = "Olovli Rubiy",
            descriptionUz = "Issiq rubin va obsidian kontrast toʻplar",
            price = 900,
            cueBallHex = 0xFFFFF1F2.toInt(),
            eightBallHex = 0xFF18181B.toInt(),
            groupColorsHex = listOf(
                0xFFFACC15.toInt(),
                0xFF2563EB.toInt(),
                0xFFEF4444.toInt(),
                0xFF8B5CF6.toInt(),
                0xFFF97316.toInt(),
                0xFF10B981.toInt(),
                0xFF9F1239.toInt()
            )
        )
    )

    val tableThemes = listOf(
        TableThemeItem(
            id = "tournament_green",
            nameUz = "Turnir Yashil",
            descriptionUz = "Klassik zumrad movut va yongʻoq yogʻoch",
            price = 0,
            feltMainHex = 0xFF0D5C3E.toInt(),
            feltCushionHex = 0xFF0A4730.toInt(),
            woodFrameHex = 0xFF4A2511.toInt(),
            metalTrimHex = 0xFFD4AF37.toInt()
        ),
        TableThemeItem(
            id = "champ_blue",
            nameUz = "Moviy Arena",
            descriptionUz = "Jahon chempionati moviy movuti",
            price = 300,
            feltMainHex = 0xFF114B7A.toInt(),
            feltCushionHex = 0xFF0D3A60.toInt(),
            woodFrameHex = 0xFF1F242B.toInt(),
            metalTrimHex = 0xFFCBD5E1.toInt()
        ),
        TableThemeItem(
            id = "royal_burgundy",
            nameUz = "Qirollik Bordo",
            descriptionUz = "Hashamatli toʻq qizil movut va qizil daraxt",
            price = 550,
            feltMainHex = 0xFF6B1626.toInt(),
            feltCushionHex = 0xFF52101D.toInt(),
            woodFrameHex = 0xFF3E1A11.toInt(),
            metalTrimHex = 0xFFEAB308.toInt()
        ),
        TableThemeItem(
            id = "obsidian_vip",
            nameUz = "Qora VIP Klub",
            descriptionUz = "Qora baxmal movut va oltin hoshiya",
            price = 1100,
            feltMainHex = 0xFF1A2226.toInt(),
            feltCushionHex = 0xFF12181B.toInt(),
            woodFrameHex = 0xFF111113.toInt(),
            metalTrimHex = 0xFFFACC15.toInt()
        )
    )

    fun cueById(id: String): CueStickItem = cues.find { it.id == id } ?: cues.first()
    fun ballThemeById(id: String): BallThemeItem = ballThemes.find { it.id == id } ?: ballThemes.first()
    fun tableThemeById(id: String): TableThemeItem = tableThemes.find { it.id == id } ?: tableThemes.first()
}

fun Int.toComposeColor(): Color = Color(this)
