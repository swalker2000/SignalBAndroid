package su.lpkm.signalb

data class DashPalette(
    val id: String,
    val title: String,
    val bg: Int,
    val bgDeep: Int,
    val surface: Int,
    val ink: Int,
    val inkSecondary: Int,
    val muted: Int,
    val accent: Int,
    val chartLine: Int,
    val chartFill: Int,
    val currentLine: Int,
    val grid: Int,
    val ok: Int,
    val alert: Int,
    val line: Int,
) {
    companion object {
        val BLUE = DashPalette(
            id = "blue",
            title = "Синяя",
            bg = 0xFF0C3156.toInt(),
            bgDeep = 0xFF08203A.toInt(),
            surface = 0xC2071C34.toInt(),
            ink = 0xFFF0F7FF.toInt(),
            inkSecondary = 0xFFB8D8F8.toInt(),
            muted = 0xFF76A9DA.toInt(),
            accent = 0xFF38BDF8.toInt(),
            chartLine = 0xFF5CE1E6.toInt(),
            chartFill = 0x335CE1E6,
            currentLine = 0xFFB8D8F8.toInt(),
            grid = 0x3376A9DA,
            ok = 0xFF34D399.toInt(),
            alert = 0xFFFB7185.toInt(),
            line = 0x57A5D4FF,
        )
        val GREEN = DashPalette(
            id = "green",
            title = "Зелёная",
            bg = 0xFF0C2E22.toInt(),
            bgDeep = 0xFF071C14.toInt(),
            surface = 0xC2072418.toInt(),
            ink = 0xFFF0FFF6.toInt(),
            inkSecondary = 0xFFB8F0D0.toInt(),
            muted = 0xFF76C49A.toInt(),
            accent = 0xFF34D399.toInt(),
            chartLine = 0xFF6EE7B7.toInt(),
            chartFill = 0x336EE7B7,
            currentLine = 0xFFB8F0D0.toInt(),
            grid = 0x3376C49A,
            ok = 0xFF34D399.toInt(),
            alert = 0xFFFB7185.toInt(),
            line = 0x5734D399,
        )
        val ORANGE = DashPalette(
            id = "orange",
            title = "Оранжевая",
            bg = 0xFF3A2410.toInt(),
            bgDeep = 0xFF241608.toInt(),
            surface = 0xC2281808.toInt(),
            ink = 0xFFFFF6EC.toInt(),
            inkSecondary = 0xFFF8D8B0.toInt(),
            muted = 0xFFD4A06A.toInt(),
            accent = 0xFFF59E0B.toInt(),
            chartLine = 0xFFFBBF24.toInt(),
            chartFill = 0x33FBBF24,
            currentLine = 0xFFF8D8B0.toInt(),
            grid = 0x33D4A06A,
            ok = 0xFF34D399.toInt(),
            alert = 0xFFFB7185.toInt(),
            line = 0x57F59E0B,
        )
        val RED = DashPalette(
            id = "red",
            title = "Красная",
            bg = 0xFF3A1218.toInt(),
            bgDeep = 0xFF24080C.toInt(),
            surface = 0xC2280C12.toInt(),
            ink = 0xFFFFF0F2.toInt(),
            inkSecondary = 0xFFF8B8C4.toInt(),
            muted = 0xFFD47A8A.toInt(),
            accent = 0xFFFB7185.toInt(),
            chartLine = 0xFFFB7185.toInt(),
            chartFill = 0x33FB7185,
            currentLine = 0xFFF8B8C4.toInt(),
            grid = 0x33D47A8A,
            ok = 0xFF34D399.toInt(),
            alert = 0xFFFB7185.toInt(),
            line = 0x57FB7185,
        )

        val ALL = listOf(BLUE, GREEN, ORANGE, RED)

        fun of(id: String): DashPalette = ALL.find { it.id == id } ?: BLUE
    }
}
