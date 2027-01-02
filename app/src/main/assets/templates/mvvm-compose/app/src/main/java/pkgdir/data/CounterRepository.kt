package __PKG__.data

class CounterRepository {
    private var value = 0
    fun increment(): Int = ++value
    fun reset(): Int {
        value = 0
        return value
    }
}
