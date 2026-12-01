package cz.kinovna.core.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kinovna.api.model.PersonDto
import cz.kinovna.core.content.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Person page (actor / creator): details, biography, titles in the library. */
@HiltViewModel
class PersonViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val library: LibraryRepository,
) : ViewModel() {
    val id: String = checkNotNull(savedState[ARG_ID])

    private val _state = MutableStateFlow<Load<PersonDto>>(Load.Loading)
    val state: StateFlow<Load<PersonDto>> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { _state.loadFrom { library.person(id) } }
    }

    companion object {
        const val ARG_ID = "id"

        /** Navigation route: `person/{id}`. */
        const val ROUTE = "person/{$ARG_ID}"

        fun route(personId: String) = "person/$personId"
    }
}
