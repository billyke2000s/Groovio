package android.net
/** Original library's media identifiers only; Windows file access is a separate adapter. */
data class Uri private constructor(private val raw: String) {
    override fun toString() = raw
    companion object {
        fun parse(value: String) = Uri(value)
    }
}
