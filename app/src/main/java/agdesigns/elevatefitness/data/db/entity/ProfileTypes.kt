package agdesigns.elevatefitness.data.db.entity


enum class Sex (val nameResKey: String){
        MALE("sexes_male"),
        FEMALE("sexes_female"),
        OTHER("sexes_other");


        companion object {
                fun fromResKey(resKey: String?): Sex{
                        for (sex in entries){
                                if (sex.nameResKey == resKey)
                                        return sex
                        }
                        return OTHER
                }

        }
}

enum class Theme (val nameResKey: String){
        SYSTEM("themes_system"),
        LIGHT("themes_light"),
        DARK("themes_dark");


        companion object {
                fun fromResKey(resKey: String?): Theme{
                        for (theme in entries){
                                if (theme.nameResKey == resKey)
                                        return theme
                        }
                        return SYSTEM
                }
        }
}