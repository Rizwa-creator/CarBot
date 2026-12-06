package com.carbot.app.engine;

import java.util.Arrays;

/** Binary min-heap of (key, node) pairs with lazy deletion (duplicates are skipped by the caller). */
final class Heap {
    private double[] key = new double[256];
    private int[] val = new int[256];
    private int size;

    void clear() {
        size = 0;
    }

    boolean isEmpty() {
        return size == 0;
    }

    void push(double k, int v) {
        if (size == key.length) {
            key = Arrays.copyOf(key, size * 2);
            val = Arrays.copyOf(val, size * 2);
        }
        int i = size++;
        while (i > 0) {
            int p = (i - 1) >> 1;
            if (key[p] <= k) break;
            key[i] = key[p];
            val[i] = val[p];
            i = p;
        }
        key[i] = k;
        val[i] = v;
    }

    /** Key of the smallest entry (call only when not empty). */
    double peekKey() {
        return key[0];
    }

    /** Removes the smallest entry and returns its node. */
    int pop() {
        int top = val[0];
        size--;
        if (size > 0) {
            double k = key[size];
            int v = val[size];
            int i = 0;
            while (true) {
                int c = 2 * i + 1;
                if (c >= size) break;
                if (c + 1 < size && key[c + 1] < key[c]) c++;
                if (key[c] >= k) break;
                key[i] = key[c];
                val[i] = val[c];
                i = c;
            }
            key[i] = k;
            val[i] = v;
        }
        return top;
    }
}
