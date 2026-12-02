package androidx.collection;

/**
 * Lightweight LongSparseArray shim delegating to framework android.util.LongSparseArray
 * for LibVLC's RendererDiscoverer index table.
 */
public class LongSparseArray<E> implements Cloneable {
    private final android.util.LongSparseArray<E> delegate;

    public LongSparseArray() {
        this.delegate = new android.util.LongSparseArray<>();
    }

    public LongSparseArray(int initialCapacity) {
        this.delegate = new android.util.LongSparseArray<>(initialCapacity);
    }

    public E get(long key) {
        return delegate.get(key);
    }

    public E get(long key, E valueIfKeyNotFound) {
        return delegate.get(key, valueIfKeyNotFound);
    }

    public void delete(long key) {
        delegate.delete(key);
    }

    public void remove(long key) {
        delegate.remove(key);
    }

    public void removeAt(int index) {
        delegate.removeAt(index);
    }

    public void put(long key, E value) {
        delegate.put(key, value);
    }

    public int size() {
        return delegate.size();
    }

    public long keyAt(int index) {
        return delegate.keyAt(index);
    }

    public E valueAt(int index) {
        return delegate.valueAt(index);
    }

    public void setValueAt(int index, E value) {
        delegate.setValueAt(index, value);
    }

    public int indexOfKey(long key) {
        return delegate.indexOfKey(key);
    }

    public int indexOfValue(E value) {
        return delegate.indexOfValue(value);
    }

    public void clear() {
        delegate.clear();
    }

    public void append(long key, E value) {
        delegate.append(key, value);
    }

    public boolean containsKey(long key) {
        return delegate.indexOfKey(key) >= 0;
    }

    public boolean isEmpty() {
        return delegate.size() == 0;
    }
}
