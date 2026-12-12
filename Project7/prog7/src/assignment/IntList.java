package assignment;

import java.io.Serializable;

// A growable list of ints, backed by an array that doubles when it fills.
public class IntList implements Serializable {
    private static final long serialVersionUID = 1L;

    // Positions, in increasing order. Only the first "size" entries are real.
    private int[] values;
    private int size;

    // Starts small, because most words occur on a page only once or twice.
    public IntList() {
        values = new int[2];
        size = 0;
    }

   // Appends a value, growing the array if it is full.
    public void add(int value) {
        if (size == values.length) {
            // Keep a minimum capacity of two in case an empty list was trimmed.
            int[] bigger = new int[Math.max(2, values.length * 2)];
            System.arraycopy(values, 0, bigger, 0, size);
            values = bigger;
        }

        values[size] = value;
        size++;
    }

    // Returns how many values are stored.
    public int size() {
        return size;
    }

    // Returns the value at an index, which must be less than size.
    public int get(int index) {
        if (index < 0 || index >= size) {
            throw new IndexOutOfBoundsException("index " + index + " of " + size);
        }
        return values[index];
    }

    // Whether this list contains a value, using binary search.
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

    // Shrinks the backing array to exactly the number of values held.
    public void trim() {
        if (size != values.length) {
            int[] exact = new int[size];
            System.arraycopy(values, 0, exact, 0, size);
            values = exact;
        }
    }
}
