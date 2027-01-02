package __PKG__.ui

import androidx.lifecycle.ViewModel
import __PKG__.data.CounterRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class CounterState(val count: Int = 0)

class CounterViewModel : ViewModel() {
    private val repository = CounterRepository()
    private val _state = MutableStateFlow(CounterState())
    val state: StateFlow<CounterState> = _state

    fun add() {
        _state.value = CounterState(repository.increment())
    }

    fun reset() {
        _state.value = CounterState(repository.reset())
    }
}
