package com.electrifiedded.archaiclib.haev.api.ree.circuit;

import java.util.Arrays;

/**
 * Sparse LU of a circuit matrix. A node of a network touches a handful of neighbours however big the
 * network is, so the cost of a solve must follow the number of elements, not the cube of the number of
 * nodes. Columns are eliminated smallest first (little fill-in) and the pivot row is the shortest one
 * whose entry is within a factor of ten of the column's largest (stable where the diagonal is zero, as
 * in the rows of voltage sources).
 */
final class SparseLU {
    private static final double THRESHOLD = 0.1;

    private final int n;
    private final int[] pivotRow, pivotCol;
    private final double[] pivot;
    private final int[][] lRows, uCols;
    private final double[][] lVals, uVals;
    private long nonZeros;

    private SparseLU(int n) {
        this.n = n;
        pivotRow = new int[n]; pivotCol = new int[n]; pivot = new double[n];
        lRows = new int[n][]; uCols = new int[n][];
        lVals = new double[n][]; uVals = new double[n][];
    }

    long nonZeros() { return nonZeros; }

    static SparseLU factor(double[][] a) {
        int n = a.length;
        int[][] ci = new int[n][];
        double[][] cv = new double[n][];
        int[] len = new int[n];
        int[] colLen = new int[n];
        for (int r = 0; r < n; r++) {
            int c = 0;
            for (double v : a[r]) if (v != 0) c++;
            ci[r] = new int[c + 4];
            cv[r] = new double[c + 4];
            for (int j = 0; j < n; j++) {
                if (a[r][j] == 0) continue;
                ci[r][len[r]] = j;
                cv[r][len[r]++] = a[r][j];
                colLen[j]++;
            }
        }
        int[][] rowsOf = new int[n][];
        int[] fill = new int[n];
        for (int j = 0; j < n; j++) rowsOf[j] = new int[colLen[j] + 4];
        for (int r = 0; r < n; r++) for (int k = 0; k < len[r]; k++) rowsOf[ci[r][k]][fill[ci[r][k]]++] = r;

        SparseLU f = new SparseLU(n);
        boolean[] colDone = new boolean[n];
        int[] pos = new int[n];
        for (int step = 0; step < n; step++) {
            int pc = -1;
            for (int j = 0; j < n; j++) if (!colDone[j] && (pc < 0 || fill[j] < fill[pc])) pc = j;
            int[] rows = rowsOf[pc];
            int cnt = fill[pc];
            double max = 0;
            double[] at = new double[cnt];
            for (int k = 0; k < cnt; k++) {
                int r = rows[k];
                for (int q = 0; q < len[r]; q++) if (ci[r][q] == pc) { at[k] = cv[r][q]; break; }
                max = Math.max(max, Math.abs(at[k]));
            }
            if (!(max > 1e-300) || !Double.isFinite(max)) return null;
            int best = -1;
            for (int k = 0; k < cnt; k++) {
                if (Math.abs(at[k]) >= THRESHOLD * max && (best < 0 || len[rows[k]] < len[rows[best]])) best = k;
            }
            int pr = rows[best];
            double piv = at[best];
            colDone[pc] = true;
            f.pivotRow[step] = pr;
            f.pivotCol[step] = pc;
            f.pivot[step] = piv;
            int un = 0;
            int[] uc = new int[len[pr] - 1];
            double[] uv = new double[len[pr] - 1];
            for (int q = 0; q < len[pr]; q++) {
                int c = ci[pr][q];
                if (c == pc) continue;
                uc[un] = c;
                uv[un++] = cv[pr][q];
                // the pivot row leaves the active part
                int[] rl = rowsOf[c];
                for (int k = 0; k < fill[c]; k++) if (rl[k] == pr) { rl[k] = rl[--fill[c]]; break; }
            }
            int[] lr = new int[cnt - 1];
            double[] lv = new double[cnt - 1];
            int ln = 0;
            for (int k = 0; k < cnt; k++) {
                if (k == best) continue;
                int r = rows[k];
                double m = at[k] / piv;
                lr[ln] = r;
                lv[ln++] = m;
                for (int q = 0; q < len[r]; q++) pos[ci[r][q]] = q + 1;
                if (len[r] + un > ci[r].length) {
                    int cap = len[r] + un + 8;
                    ci[r] = Arrays.copyOf(ci[r], cap);
                    cv[r] = Arrays.copyOf(cv[r], cap);
                }
                for (int q = 0; q < un; q++) {
                    int c = uc[q];
                    if (pos[c] > 0) { cv[r][pos[c] - 1] -= m * uv[q]; continue; }
                    ci[r][len[r]] = c;
                    cv[r][len[r]++] = -m * uv[q];
                    if (fill[c] == rowsOf[c].length) rowsOf[c] = Arrays.copyOf(rowsOf[c], fill[c] * 2 + 4);
                    rowsOf[c][fill[c]++] = r;
                }
                int gone = pos[pc] - 1;
                for (int q = 0; q < len[r]; q++) pos[ci[r][q]] = 0;
                len[r]--;
                ci[r][gone] = ci[r][len[r]];
                cv[r][gone] = cv[r][len[r]];
            }
            f.uCols[step] = uc;
            f.uVals[step] = uv;
            f.lRows[step] = lr;
            f.lVals[step] = lv;
            f.nonZeros += un + ln + 1;
        }
        return f;
    }

    double[] solve(double[] b) {
        double[] y = b.clone();
        for (int k = 0; k < n; k++) {
            double t = y[pivotRow[k]];
            if (t == 0) continue;
            int[] r = lRows[k];
            double[] v = lVals[k];
            for (int q = 0; q < r.length; q++) y[r[q]] -= v[q] * t;
        }
        double[] x = new double[n];
        for (int k = n - 1; k >= 0; k--) {
            double s = y[pivotRow[k]];
            int[] c = uCols[k];
            double[] v = uVals[k];
            for (int q = 0; q < c.length; q++) s -= v[q] * x[c[q]];
            x[pivotCol[k]] = s / pivot[k];
        }
        return x;
    }
}
