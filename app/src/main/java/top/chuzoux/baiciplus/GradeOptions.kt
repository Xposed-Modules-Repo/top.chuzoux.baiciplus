package top.chuzoux.baiciplus

/**
 * 百词斩 grade 数值与界面年级名称的映射。
 * 配置界面只显示可读名称，保存时仍写入对应的 grade 整数。
 */
object GradeOptions {
    val values: IntArray = intArrayOf(
        1, 2, 3, 4, 5, 6,
        7, 8, 9,
        10, 11, 12, 13,
        14, 15, 16, 17,
        18, 19,
        20, 21, 22,
        23, 24
    )

    val labels: Array<String> = arrayOf(
        "一年级", "二年级", "三年级", "四年级", "五年级", "六年级",
        "初一", "初二", "初三",
        "高一", "高二", "高三", "高三（grade 13）",
        "大一", "大二", "大三", "大四",
        "硕士生", "博士生",
        "小班", "中班", "大班",
        "工作党", "其他"
    )

    fun indexOfGrade(grade: Int): Int {
        val index = values.indexOf(grade)
        return if (index >= 0) index else 0
    }

    fun gradeAt(position: Int): Int = values.getOrElse(position) { values[0] }

    fun labelOf(grade: Int): String = labels[indexOfGrade(grade)]

    fun isValid(grade: Int): Boolean = values.contains(grade)
}
