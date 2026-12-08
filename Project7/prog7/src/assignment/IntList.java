package assignment;

import java.io.Serializable;

/**
 * A growable list of ints, backed by an array that doubles when it fills.
 *
 * The index stores, for every word on every page, the positions at which that word
 * occurs. On the larger test web that is several million numbers, so the obvious
 * choice of {@code ArrayList<Integer>} is expensive: every position becomes a boxed
 * Integer object, which costs roughly sixteen bytes plus a four or eight byte
 * reference instead of the four bytes the number actually needs. Storing them in an
 * int[] removes that overhead entirely.
 *
 * Adding is amortized O(1): most adds write one slot, and the occasional doubling
 * copies n elements but happens only after n adds since the last one.
 */
public class IntList implements Serializable {
    private static final long serialVersionUID = 1L;

    /** Positions, in increasing order. Only the first {@code size} entries are real. */
    private int[] values;
    private int size;

    /** Starts small, because most words occur on a page only once or twice. */
    public IntList() {
        values = new int[2];
        size = 0;
    }

    /** Appends a value, growing the array if it is full. */
    public void add(int value) {
        if (size == values.length) {
            int[] bigger = new int[values.length * 2];
            System.arraycopy(values, 0, bigger, 0, size);
            values = bigger;
        }
        values[size] = value;
        size++;
    }

    /** @return how many values are stored. */
    public int size() {
        return size;
    }

    /** @return the value at an index, which must be less than {@link #size()}. */
    public int get(int index) {
        if (index < 0 || index >= size) {
            throw new IndexOutOfBoundsException("index " + index + " of " + size);
        }
        return values[index];
    }

    /**
     * Whether this list contains a value, using binary search.
     *
     * Positions are always added in increasing order as a page is read left to right,
     * so the array is already sorted and a phrase query can ask "is this word also at
     * position p?" in O(log n) instead of scanning.
     */
    public boolean contains(int value) {
        int low = 0;
        int high = size - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            if (values[middle] == value) {
                return true;
            }
            if (values[middle] < value) {
                low = middle + 1;
            } else {
                high = middle - 1;
            }
        }
        return false;
    }

    /**
     * Shrinks the backing array to exactly the number of values held.
     *
     * Called once after crawling. Up to half of a doubled array is unused space, and
     * since the index is written to disk and then read back for every query, it is
     * worth paying one pass over the data to avoid storing and reloading that waste.
     */
    public void trim() {
        if (size != values.length) {
            int[] exact = new int[size];
            System.arraycopy(values, 0, exact, 0, size);
            values = exact;
        }
    }
}
