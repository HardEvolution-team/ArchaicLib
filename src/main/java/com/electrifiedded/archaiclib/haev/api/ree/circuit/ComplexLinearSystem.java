package com.electrifiedded.archaiclib.haev.api.ree.circuit;

import com.electrifiedded.archaiclib.haev.api.ree.Complex;

/**
 * Solves a dense complex linear system {@code A x = b} by Gaussian elimination with partial
 * pivoting. Small (a handful of unknowns per network), so a dense direct solve is simpler and more
 * robust than anything iterative. Used by {@link Circuit} to solve the MNA matrix each step.
 */
final class ComplexLinearSystem {

    private final Complex[][] a;
    private final Complex[] b;
    private final int n;

    ComplexLinearSystem(int n) {
        this.n = n;
        this.a = new Complex[n][n];
        this.b = new Complex[n];
        for (int i = 0; i < n; i++) {
            b[i] = Complex.ZERO;
            for (int j = 0; j < n; j++) a[i][j] = Complex.ZERO;
        }
    }

    void add(int row, int col, Complex value) {
        a[row][col] = a[row][col].add(value);
    }

    void addRhs(int row, Complex value) {
        b[row] = b[row].add(value);
    }

    /** Returns the solution vector {@code x}, or {@code null} if the system is singular. */
    Complex[] solve() {
        // Work on copies so the instance can be inspected/reused.
        Complex[][] m = new Complex[n][n];
        Complex[] r = new Complex[n];
        for (int i = 0; i < n; i++) {
            r[i] = b[i];
            System.arraycopy(a[i], 0, m[i], 0, n);
        }

        for (int col = 0; col < n; col++) {
            // Partial pivot: largest-magnitude entry in this column at or below the diagonal.
            int pivot = col;
            double best = m[col][col].abs();
            for (int row = col + 1; row < n; row++) {
                double mag = m[row][col].abs();
                if (mag > best) { best = mag; pivot = row; }
            }
            if (best < 1e-18) return null; // singular

            if (pivot != col) {
                Complex[] tmp = m[pivot]; m[pivot] = m[col]; m[col] = tmp;
                Complex tr = r[pivot]; r[pivot] = r[col]; r[col] = tr;
            }

            Complex diag = m[col][col];
            for (int row = col + 1; row < n; row++) {
                Complex factor = m[row][col].divide(diag);
                if (factor.isZero()) continue;
                for (int k = col; k < n; k++) {
                    m[row][k] = m[row][k].subtract(factor.multiply(m[col][k]));
                }
                r[row] = r[row].subtract(factor.multiply(r[col]));
            }
        }

        // Back-substitution.
        Complex[] x = new Complex[n];
        for (int row = n - 1; row >= 0; row--) {
            Complex sum = r[row];
            for (int k = row + 1; k < n; k++) {
                sum = sum.subtract(m[row][k].multiply(x[k]));
            }
            x[row] = sum.divide(m[row][row]);
        }
        return x;
    }
}
