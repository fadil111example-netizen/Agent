package __PKG__

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class PostsState(val loading: Boolean = true, val posts: List<Post> = emptyList(), val error: String? = null)

class PostsViewModel : ViewModel() {
    private val _state = MutableStateFlow(PostsState())
    val state: StateFlow<PostsState> = _state

    init {
        load()
    }

    fun load() {
        _state.value = PostsState()
        viewModelScope.launch {
            _state.value = try {
                PostsState(loading = false, posts = Api.instance.posts())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PostsState(loading = false, error = e.message)
            }
        }
    }
}
