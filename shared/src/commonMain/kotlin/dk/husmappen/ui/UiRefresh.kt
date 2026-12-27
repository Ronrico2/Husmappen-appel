package dk.husmappen.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** Tælles op når sproget skifter, så alle skærme tegnes forfra med de nye tekster. */
object UiRefresh {
    var epoch by mutableIntStateOf(0)
}
