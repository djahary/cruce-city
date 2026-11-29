package com.cruceelmilagro.app.ui.base

import androidx.lifecycle.ViewModel

sealed class UiState<out T> {
    data object Loading : UiState<Nothing>()
    data class Success<T>(val data: T) : UiState<T>()
    data class Error(val message: String) : UiState<Nothing>()
}

abstract class BaseViewModel : ViewModel() {
    // Aquí puedes colocar lógica compartida para todos los ViewModels si es necesario
}
