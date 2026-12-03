package id.pastibangun

/** Mereset keadaan global (objek singleton) supaya tes tidak saling mencemari. */
object TestState {
    fun reset() {
        MusicController.service = null
        MusicController.playing.value = false
        MusicController.musicActive.value = false
        MusicController.weather.value = null
        MusicController.title.value = ""
        MusicController.remainingMs.value = -1L
        MusicController.weatherPosMs = -1L
        MusicController.notice.value = null
        UiFlags.clockTicks = 0L; UiFlags.frameTicks = 0L
        RingController.session = null
        RingController.ui.value = null
        RingController.test = false
        UiFlags.frozenT = 0L
        UiFlags.animate = true
    }
}
