package com.klein.studentplanner.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope

internal class AssignmentViewModel(private val store: AssignmentStore) : ViewModel() {
    val state = store.state
    val events = store.events

    init {
        store.startIn(viewModelScope)
        store.dispatch(AssignmentAction.Load)
    }

    fun dispatch(action: AssignmentAction.UserAction) = store.dispatch(action)

    override fun onCleared() = store.close()
}
