package com.klein.studentplanner.presentation

import androidx.lifecycle.ViewModel

internal class AssignmentViewModel(private val store: AssignmentStore) : ViewModel() {
    val state: AssignmentListState get() = store.state

    init {
        store.dispatch(AssignmentAction.Load)
    }

    fun dispatch(action: AssignmentAction.UserAction) = store.dispatch(action)
}
