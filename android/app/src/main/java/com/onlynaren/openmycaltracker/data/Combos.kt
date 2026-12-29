package com.onlynaren.openmycaltracker.data

/** One food inside a combo, with the quantity and prep style it is logged at. */
data class ComboItem(
    val foodId: String,
    val quantity: Double,
    val prepStyle: String = "standard"
)

data class ComboPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val items: List<ComboItem>
)

/**
 * The same six 1-tap combos the web app ships in `src/data/combos.ts`.
 *
 * Ids, names, subtitles, quantities and prep styles are kept identical on purpose: a combo logged
 * here has to produce the same log entries the web app produces, so the two stay interchangeable.
 * Change both files together.
 */
val COMBO_PRESETS: List<ComboPreset> = listOf(
    ComboPreset(
        id = "combo_idli_vada",
        name = "Classic Idli Vada Breakfast",
        subtitle = "2 Idlis + 1 Medu Vada + Tiffin Sambar + Coconut Chutney",
        items = listOf(
            ComboItem("si_idli", 2.0),
            ComboItem("si_medu_vada", 1.0),
            ComboItem("ss_tiffin_sambar", 1.0),
            ComboItem("ss_coconut_chutney", 1.0)
        )
    ),
    ComboPreset(
        id = "combo_masala_dosa",
        name = "Masala Dosa Set",
        subtitle = "1 Masala Dosa + Tiffin Sambar + Coconut & Red Chutney",
        items = listOf(
            ComboItem("si_masala_dosa", 1.0),
            ComboItem("ss_tiffin_sambar", 1.0),
            ComboItem("ss_coconut_chutney", 1.0),
            ComboItem("ss_red_chutney", 0.5)
        )
    ),
    ComboPreset(
        id = "combo_pongal_vada",
        name = "Pongal + Vada Combo",
        subtitle = "1 Ven Pongal + 1 Medu Vada + Sambar + Coconut Chutney",
        items = listOf(
            ComboItem("si_ven_pongal", 1.0),
            ComboItem("si_medu_vada", 1.0),
            ComboItem("ss_tiffin_sambar", 1.0),
            ComboItem("ss_coconut_chutney", 1.0)
        )
    ),
    ComboPreset(
        id = "combo_si_meals",
        name = "South Indian Lunch Meals",
        subtitle = "2 katori Rice + Sambar + Rasam + Poriyal + Curd + Appalam",
        items = listOf(
            ComboItem("rm_steamed_white_rice", 2.0),
            ComboItem("ss_meals_sambar", 1.0),
            ComboItem("ss_rasam", 1.0),
            ComboItem("ss_poriyal", 1.0),
            ComboItem("ss_curd", 0.5),
            ComboItem("ss_appalam", 1.0)
        )
    ),
    ComboPreset(
        id = "combo_chapati_dal_paneer",
        name = "North Indian Dinner",
        subtitle = "2 Chapatis + Dal Tadka + Palak Paneer",
        items = listOf(
            ComboItem("pi_chapati", 2.0),
            ComboItem("pi_dal_tadka", 1.0),
            ComboItem("pi_palak_paneer", 1.0)
        )
    ),
    ComboPreset(
        id = "combo_kaapi_snack",
        name = "Evening Filter Coffee + Sundal",
        subtitle = "1 Filter Coffee + 1 katori Chickpea Sundal",
        items = listOf(
            ComboItem("sb_filter_coffee", 1.0),
            ComboItem("sb_sundal", 1.0)
        )
    )
)
