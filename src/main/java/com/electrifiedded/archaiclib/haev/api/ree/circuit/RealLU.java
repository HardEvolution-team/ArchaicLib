package com.electrifiedded.archaiclib.haev.api.ree.circuit;

/**
 * Dense real LU factorization with partial pivoting — the workhorse of the time-domain solver. A
 * linear circuit at a fixed step size has a constant MNA matrix, so it is factored once per solve
 * and every time step is only a forward/back substitution ({@code O(n²)} instead of {@code O(n³)}).
 */
final class RealLU {

    private final int n;
    private final double[][] lu;
    private final int[] perm;

    private RealLU(int n, double[][] lu, int[] perm) {
        this.n = n;
        this.lu = lu;
        this.perm = perm;
        this.sparse = null;
    }

    /** From this size on the sparse factorization is the cheaper one. */
    static final int SPARSE_FROM = 24;
    private final SparseLU sparse;

    private RealLU(SparseLU s, int n) {
        this.n = n;
        this.lu = null;
        this.perm = null;
        this.sparse = s;
    }

    /** Multiplications one {@link #solve} takes. */
    long solveCost() { return sparse != null ? sparse.nonZeros() : (long) n * n; }

    /** Factor {@code a} (not modified). Returns null if singular. */
    static RealLU factor(double[][] a) {
        int n = a.length;
        if (n >= SPARSE_FROM) {
            SparseLU s = SparseLU.factor(a);
            return s == null ? null : new RealLU(s, n);
        }
        double[][] m = new double[n][];
        for (int i = 0; i < n; i++) m[i] = a[i].clone();
        int[] perm = new int[n];
        for (int i = 0; i < n; i++) perm[i] = i;

        for (int col = 0; col < n; col++) {
            int pivot = col;
            double best = Math.abs(m[col][col]);
            for (int row = col + 1; row < n; row++) {
                double mag = Math.abs(m[row][col]);
                if (mag > best) { best = mag; pivot = row; }
            }
            if (best < 1e-300 || !Double.isFinite(best)) return null;
            if (pivot != col) {
                double[] t = m[pivot]; m[pivot] = m[col]; m[col] = t;
                int tp = perm[pivot]; perm[pivot] = perm[col]; perm[col] = tp;
            }
            double[] pr = m[col];
            double inv = 1.0 / pr[col];
            for (int row = col + 1; row < n; row++) {
                double[] rr = m[row];
                double f = rr[col] * inv;
                if (f == 0) continue;
                rr[col] = f;
                for (int k = col + 1; k < n; k++) rr[k] -= f * pr[k];
            }
        }
        return new RealLU(n, m, perm);
    }

    /** Solve {@code A x = b}. */
    double[] solve(double[] b) {
        if (sparse != null) return sparse.solve(b);
        double[] y = new double[n];
        for (int i = 0; i < n; i++) {
            double s = b[perm[i]];
            double[] row = lu[i];
            for (int k = 0; k < i; k++) s -= row[k] * y[k];
            y[i] = s;
        }
        for (int i = n - 1; i >= 0; i--) {
            double s = y[i];
            double[] row = lu[i];
            for (int k = i + 1; k < n; k++) s -= row[k] * y[k];
            y[i] = s / row[i];
        }
        return y;
    }
}
