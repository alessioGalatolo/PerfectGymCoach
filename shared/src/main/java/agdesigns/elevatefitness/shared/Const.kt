package agdesigns.elevatefitness.shared

// path for wear-phone communication of workout images
const val WORKOUT_IMAGES_PATH = "/workout_images"
const val MEDIA_IMAGES_PATH = "/media_images"
// path prefix of the data items carrying raw sensor recordings (one per set) from watch to phone
const val SENSOR_RECORDING_PATH = "/sensor_recording"
// bridge tag of the phone's ongoing workout notification (a Live Update). While the watch shows
// its own workout Live Update it stops bridging this tag, so the user doesn't get both
const val WORKOUT_NOTIFICATION_BRIDGE_TAG = "ongoing_workout"
