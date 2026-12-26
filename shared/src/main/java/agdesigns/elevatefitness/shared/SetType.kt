package agdesigns.elevatefitness.shared

import androidx.annotation.DrawableRes

enum class SetType(val nameResKey: String, @DrawableRes val icon: Int) {
    WARMUP("set_types_warmup", R.drawable.ic_thermostat),
    NORMAL("set_types_normal", R.drawable.ic_trending_flat),
    DROP_SET("set_types_drop_set", R.drawable.ic_trending_down),
    FAILURE("set_types_failure", R.drawable.ic_whatshot),
    AWESOME("set_types_awesome", R.drawable.ic_auto_awesome);

    val displayRes: Int
        get() = when (this) {
            WARMUP -> R.string.set_types_warmup
            NORMAL -> R.string.set_types_normal
            DROP_SET -> R.string.set_types_drop_set
            FAILURE -> R.string.set_types_failure
            AWESOME -> R.string.set_types_awesome
        }

    companion object {
        val visibleEntries: List<SetType>
            get() = listOf(WARMUP, NORMAL, DROP_SET, FAILURE)

        fun fromResKey(resKey: String?): SetType {
            when (resKey) {
                "set_types_warmup" -> return WARMUP
                "set_types_normal" -> return NORMAL
                "set_types_drop_set" -> return DROP_SET
                "set_types_failure" -> return FAILURE
                "set_types_awesome" -> return AWESOME
            }
            return NORMAL
        }
    }
}