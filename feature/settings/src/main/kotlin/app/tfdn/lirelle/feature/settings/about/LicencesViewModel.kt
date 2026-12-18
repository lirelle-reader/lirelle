package app.tfdn.lirelle.feature.settings.about

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the app ships and its licences, read once for the licences' screens. */
@Inject
@ViewModelKey(LicencesViewModel::class)
@ContributesIntoMap(ViewModelScope::class)
class LicencesViewModel(source: LicencesSource) : ViewModel() {

    private val read = MutableStateFlow<Licences?>(null)

    /** Null while the list is read. */
    val licences: StateFlow<Licences?> = read.asStateFlow()

    init {
        viewModelScope.launch { read.value = source.load() }
    }
}
