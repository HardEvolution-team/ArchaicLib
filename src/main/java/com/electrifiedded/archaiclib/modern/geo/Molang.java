package com.electrifiedded.archaiclib.modern.geo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tiny Molang (Bedrock/GeckoLib expression) compiler: numbers, + - * / %, parentheses, unary minus,
 * comparisons, && || !, ternary ?:, math.* functions (trig in DEGREES like Bedrock), query.* / variable.*.
 * Unknown identifiers evaluate to 0 (Blockbench exports junk like "0+easeOutSine").
 * Compiled expressions are cached by source text.
 */
public final class Molang {
    /** Values the expression can read. anim_time = seconds since the animation started. */
    public interface Context {
        double animTime();
        double lifeTime();
        default double variable(String name) { return 0; }
    }

    public interface Expr {
        double eval(Context ctx);
        default boolean isConstant() { return false; }
    }

    public static final class Const implements Expr {
        public final double value;
        public Const(double v) { value = v; }
        @Override public double eval(Context ctx) { return value; }
        @Override public boolean isConstant() { return true; }
    }

    public static final Expr ZERO = new Const(0);
    private static final Map<String, Expr> CACHE = new ConcurrentHashMap<>();

    private Molang() {}

    public static Expr constant(double v) { return v == 0 ? ZERO : new Const(v); }

    public static Expr compile(String src) {
        if (src == null) return ZERO;
        String s = src.trim();
        if (s.isEmpty()) return ZERO;
        try { return constant(Double.parseDouble(s)); } catch (NumberFormatException ignored) {}
        return CACHE.computeIfAbsent(s, k -> {
            try {
                Parser p = new Parser(k.toLowerCase(Locale.ROOT));
                Expr e = p.ternary();
                return fold(e);
            } catch (RuntimeException ex) {
                return ZERO;
            }
        });
    }

    private static Expr fold(Expr e) {
        if (e instanceof Const) return e;
        if (e instanceof Dyn && ((Dyn) e).pure) {
            try { return constant(e.eval(null)); } catch (RuntimeException ignored) {}
        }
        return e;
    }

    /** non-constant node; pure = no query/variable below (can be folded) */
    private abstract static class Dyn implements Expr { boolean pure; }

    private static final class Parser {
        final String s; int i;
        Parser(String s) { this.s = s; }

        void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
        boolean eat(String t) { ws(); if (s.startsWith(t, i)) { i += t.length(); return true; } return false; }

        Expr ternary() {
            Expr c = or();
            if (eat("?")) {
                Expr a = ternary();
                Expr b = eat(":") ? ternary() : ZERO;
                return node(c, a, b, (x, y, z) -> x != 0 ? y : z, true);
            }
            return c;
        }
        Expr or() { Expr l = and(); while (eat("||")) { Expr r = and(); l = bin(l, r, (a, b) -> (a != 0 || b != 0) ? 1 : 0); } return l; }
        Expr and() { Expr l = cmp(); while (eat("&&")) { Expr r = cmp(); l = bin(l, r, (a, b) -> (a != 0 && b != 0) ? 1 : 0); } return l; }
        Expr cmp() {
            Expr l = add();
            while (true) {
                if (eat("<=")) { Expr r = add(); l = bin(l, r, (a, b) -> a <= b ? 1 : 0); }
                else if (eat(">=")) { Expr r = add(); l = bin(l, r, (a, b) -> a >= b ? 1 : 0); }
                else if (eat("==")) { Expr r = add(); l = bin(l, r, (a, b) -> a == b ? 1 : 0); }
                else if (eat("!=")) { Expr r = add(); l = bin(l, r, (a, b) -> a != b ? 1 : 0); }
                else if (eat("<")) { Expr r = add(); l = bin(l, r, (a, b) -> a < b ? 1 : 0); }
                else if (eat(">")) { Expr r = add(); l = bin(l, r, (a, b) -> a > b ? 1 : 0); }
                else return l;
            }
        }
        Expr add() {
            Expr l = mul();
            while (true) {
                if (eat("+")) { Expr r = mul(); l = bin(l, r, Double::sum); }
                else if (eat("-")) { Expr r = mul(); l = bin(l, r, (a, b) -> a - b); }
                else return l;
            }
        }
        Expr mul() {
            Expr l = unary();
            while (true) {
                if (eat("*")) { Expr r = unary(); l = bin(l, r, (a, b) -> a * b); }
                else if (eat("/")) { Expr r = unary(); l = bin(l, r, (a, b) -> b == 0 ? 0 : a / b); }
                else if (eat("%")) { Expr r = unary(); l = bin(l, r, (a, b) -> b == 0 ? 0 : a % b); }
                else return l;
            }
        }
        Expr unary() {
            if (eat("-")) { Expr e = unary(); return un(e, a -> -a); }
            if (eat("!")) { Expr e = unary(); return un(e, a -> a == 0 ? 1 : 0); }
            if (eat("+")) return unary();
            return primary();
        }
        Expr primary() {
            ws();
            if (eat("(")) { Expr e = ternary(); eat(")"); return e; }
            int st = i;
            char c = i < s.length() ? s.charAt(i) : 0;
            if (Character.isDigit(c) || c == '.') {
                while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++;
                return constant(Double.parseDouble(s.substring(st, i)));
            }
            if (Character.isLetter(c) || c == '_') {
                while (i < s.length() && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_' || s.charAt(i) == '.')) i++;
                String id = s.substring(st, i);
                if (eat("(")) {
                    List<Expr> args = new ArrayList<>();
                    if (!eat(")")) {
                        do { args.add(ternary()); } while (eat(","));
                        eat(")");
                    }
                    return call(id, args);
                }
                return ident(id);
            }
            throw new IllegalStateException("bad molang at " + i + ": " + s);
        }

        Expr ident(String id) {
            String n = id.replace("q.", "query.").replace("v.", "variable.").replace("t.", "temp.");
            switch (n) {
                case "query.anim_time": return dyn(ctx -> ctx.animTime());
                case "query.life_time": return dyn(ctx -> ctx.lifeTime());
                case "math.pi": return constant(Math.PI);
                default:
                    if (n.startsWith("variable.") || n.startsWith("temp.")) {
                        String vn = n.substring(n.indexOf('.') + 1);
                        return dyn(ctx -> ctx.variable(vn));
                    }
                    return ZERO; // unsupported query / junk
            }
        }

        Expr call(String fn, List<Expr> a) {
            String f = fn.startsWith("math.") ? fn.substring(5) : fn;
            Expr x = a.isEmpty() ? ZERO : a.get(0);
            Expr y = a.size() > 1 ? a.get(1) : ZERO;
            Expr z = a.size() > 2 ? a.get(2) : ZERO;
            switch (f) {
                case "sin": return un(x, v -> Math.sin(Math.toRadians(v)));
                case "cos": return un(x, v -> Math.cos(Math.toRadians(v)));
                case "asin": return un(x, v -> Math.toDegrees(Math.asin(v)));
                case "acos": return un(x, v -> Math.toDegrees(Math.acos(v)));
                case "atan": return un(x, v -> Math.toDegrees(Math.atan(v)));
                case "atan2": return bin(x, y, (p, q) -> Math.toDegrees(Math.atan2(p, q)));
                case "abs": return un(x, Math::abs);
                case "sqrt": return un(x, Math::sqrt);
                case "exp": return un(x, Math::exp);
                case "ln": return un(x, Math::log);
                case "floor": return un(x, Math::floor);
                case "ceil": return un(x, Math::ceil);
                case "round": return un(x, v -> (double) Math.round(v));
                case "trunc": return un(x, v -> v < 0 ? Math.ceil(v) : Math.floor(v));
                case "pow": return bin(x, y, Math::pow);
                case "min": return bin(x, y, Math::min);
                case "max": return bin(x, y, Math::max);
                case "mod": return bin(x, y, (p, q) -> q == 0 ? 0 : p % q);
                case "clamp": return node(x, y, z, (v, lo, hi) -> Math.max(lo, Math.min(hi, v)), true);
                case "lerp": return node(x, y, z, (p, q, t) -> p + (q - p) * t, true);
                case "random": return node(x, y, ZERO, (lo, hi, u) -> lo + Math.random() * (hi - lo), false);
                default: return ZERO;
            }
        }
    }

    interface F1 { double f(double a); }
    interface F2 { double f(double a, double b); }
    interface F3 { double f(double a, double b, double c); }

    private static Expr dyn(java.util.function.ToDoubleFunction<Context> f) {
        Dyn d = new Dyn() { @Override public double eval(Context ctx) { return f.applyAsDouble(ctx); } };
        d.pure = false;
        return d;
    }
    private static boolean pure(Expr e) { return e instanceof Const || (e instanceof Dyn && ((Dyn) e).pure); }
    private static Expr un(Expr a, F1 f) {
        Dyn d = new Dyn() { @Override public double eval(Context ctx) { return f.f(a.eval(ctx)); } };
        d.pure = pure(a);
        return fold(d);
    }
    private static Expr bin(Expr a, Expr b, F2 f) {
        Dyn d = new Dyn() { @Override public double eval(Context ctx) { return f.f(a.eval(ctx), b.eval(ctx)); } };
        d.pure = pure(a) && pure(b);
        return fold(d);
    }
    private static Expr node(Expr a, Expr b, Expr c, F3 f, boolean canFold) {
        Dyn d = new Dyn() { @Override public double eval(Context ctx) { return f.f(a.eval(ctx), b.eval(ctx), c.eval(ctx)); } };
        d.pure = canFold && pure(a) && pure(b) && pure(c);
        return fold(d);
    }
}
