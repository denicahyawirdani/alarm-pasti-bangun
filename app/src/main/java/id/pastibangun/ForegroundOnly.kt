package id.pastibangun

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

/**
 * Menjalankan [block] hanya selagi Activity terlihat (STARTED). Saat aplikasi masuk latar belakang atau layar mati, blok
 * dibatalkan total sehingga tidak ada lagi pembangunan CPU; saat kembali terlihat, blok dimulai dari awal.
 *
 * Jangan memakai `LaunchedEffect { while (true) { ...; delay(...) } }` langsung: coroutine seperti itu terikat pada
 * komposisi, bukan pada layar, jadi tetap berjalan selama proses hidup walau aplikasi sudah di latar.
 */
@Composable
fun WhileStarted(key: Any? = Unit, block: suspend () -> Unit) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, key) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { block() } }
}
