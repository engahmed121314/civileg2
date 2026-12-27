// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package org.junit;

import java.util.Arrays;
import java.util.Objects;

/**
 * A stand-in for the JUnit 4 assertions the tests use, for typechecking and running a test offline.
 *
 * Every assertion throws AssertionError when it does not hold. It used to return silently, which made this file a way to
 * compile a test and never to fail one: a lane that compiled its test together with this stub and ran it got a pass out
 * of an assertion that was false. A stub that cannot fail is worse than no stub, because it reports green.
 *
 * The messages follow JUnit's shape closely enough to read in a failure log: "expected:<x> but was:<y>", or the
 * caller's own message when one is given.
 */
public class Assert {

    public static void fail(String m) {
        throw new AssertionError(m == null ? "" : m);
    }

    private static String format(Object expected, Object actual) {
        return "expected:<" + expected + "> but was:<" + actual + ">";
    }

    private static String withMessage(String m, Object expected, Object actual) {
        return m == null ? format(expected, actual) : m + " " + format(expected, actual);
    }

    public static void assertTrue(boolean c) { if (!c) fail(null); }
    public static void assertTrue(String m, boolean c) { if (!c) fail(m); }
    public static void assertFalse(boolean c) { if (c) fail(null); }
    public static void assertFalse(String m, boolean c) { if (c) fail(m); }

    public static void assertEquals(double e, double a, double d) { assertEquals(null, e, a, d); }
    public static void assertEquals(String m, double e, double a, double d) {
        boolean ok = (Double.isNaN(e) && Double.isNaN(a)) || Math.abs(e - a) <= d;
        if (!ok) fail(withMessage(m, e, a));
    }

    public static void assertEquals(Object e, Object a) { assertEquals(null, e, a); }
    public static void assertEquals(String m, Object e, Object a) {
        if (!Objects.equals(e, a)) fail(withMessage(m, e, a));
    }

    public static void assertEquals(long e, long a) { assertEquals(null, e, a); }
    public static void assertEquals(String m, long e, long a) {
        if (e != a) fail(withMessage(m, e, a));
    }

    public static void assertNotEquals(Object e, Object a) { assertNotEquals(null, e, a); }
    public static void assertNotEquals(String m, Object e, Object a) {
        if (Objects.equals(e, a)) fail(m == null ? "values should differ but were:<" + a + ">" : m);
    }

    public static void assertNotEquals(long e, long a) { assertNotEquals(null, e, a); }
    public static void assertNotEquals(String m, long e, long a) {
        if (e == a) fail(m == null ? "values should differ but were:<" + a + ">" : m);
    }

    public static void assertNotEquals(double e, double a, double d) { assertNotEquals(null, e, a, d); }
    public static void assertNotEquals(String m, double e, double a, double d) {
        boolean same = (Double.isNaN(e) && Double.isNaN(a)) || Math.abs(e - a) <= d;
        if (same) fail(m == null ? "values should differ but were:<" + a + ">" : m);
    }

    public static void assertSame(Object e, Object a) { assertSame(null, e, a); }
    public static void assertSame(String m, Object e, Object a) {
        if (e != a) fail(withMessage(m, e, a));
    }

    public static void assertNotSame(Object e, Object a) { assertNotSame(null, e, a); }
    public static void assertNotSame(String m, Object e, Object a) {
        if (e == a) fail(m == null ? "objects should differ but were the same:<" + a + ">" : m);
    }

    public static void assertArrayEquals(Object[] e, Object[] a) { assertArrayEquals(null, e, a); }
    public static void assertArrayEquals(String m, Object[] e, Object[] a) {
        if (!Arrays.deepEquals(e, a)) fail(withMessage(m, Arrays.toString(e), Arrays.toString(a)));
    }

    public static void assertArrayEquals(double[] e, double[] a) { assertArrayEquals(null, e, a, 0.0); }
    public static void assertArrayEquals(String m, double[] e, double[] a) { assertArrayEquals(m, e, a, 0.0); }
    public static void assertArrayEquals(double[] e, double[] a, double d) { assertArrayEquals(null, e, a, d); }
    public static void assertArrayEquals(String m, double[] e, double[] a, double d) {
        if (e == null || a == null || e.length != a.length) { fail(withMessage(m, Arrays.toString(e), Arrays.toString(a))); return; }
        for (int i = 0; i < e.length; i++) {
            boolean ok = (Double.isNaN(e[i]) && Double.isNaN(a[i])) || Math.abs(e[i] - a[i]) <= d;
            if (!ok) { fail(withMessage(m, Arrays.toString(e), Arrays.toString(a))); return; }
        }
    }

    public static void assertArrayEquals(float[] e, float[] a) { assertArrayEquals(null, e, a, 0.0f); }
    public static void assertArrayEquals(String m, float[] e, float[] a) { assertArrayEquals(m, e, a, 0.0f); }
    public static void assertArrayEquals(float[] e, float[] a, float d) { assertArrayEquals(null, e, a, d); }
    public static void assertArrayEquals(String m, float[] e, float[] a, float d) {
        if (e == null || a == null || e.length != a.length) { fail(withMessage(m, Arrays.toString(e), Arrays.toString(a))); return; }
        for (int i = 0; i < e.length; i++) {
            boolean ok = (Float.isNaN(e[i]) && Float.isNaN(a[i])) || Math.abs(e[i] - a[i]) <= d;
            if (!ok) { fail(withMessage(m, Arrays.toString(e), Arrays.toString(a))); return; }
        }
    }

    public static void assertArrayEquals(long[] e, long[] a) { assertArrayEquals(null, e, a); }
    public static void assertArrayEquals(String m, long[] e, long[] a) {
        if (!Arrays.equals(e, a)) fail(withMessage(m, Arrays.toString(e), Arrays.toString(a)));
    }

    public static void assertArrayEquals(int[] e, int[] a) { assertArrayEquals(null, e, a); }
    public static void assertArrayEquals(String m, int[] e, int[] a) {
        if (!Arrays.equals(e, a)) fail(withMessage(m, Arrays.toString(e), Arrays.toString(a)));
    }

    public static void assertArrayEquals(short[] e, short[] a) { assertArrayEquals(null, e, a); }
    public static void assertArrayEquals(String m, short[] e, short[] a) {
        if (!Arrays.equals(e, a)) fail(withMessage(m, Arrays.toString(e), Arrays.toString(a)));
    }

    public static void assertArrayEquals(byte[] e, byte[] a) { assertArrayEquals(null, e, a); }
    public static void assertArrayEquals(String m, byte[] e, byte[] a) {
        if (!Arrays.equals(e, a)) fail(withMessage(m, Arrays.toString(e), Arrays.toString(a)));
    }

    public static void assertArrayEquals(char[] e, char[] a) { assertArrayEquals(null, e, a); }
    public static void assertArrayEquals(String m, char[] e, char[] a) {
        if (!Arrays.equals(e, a)) fail(withMessage(m, Arrays.toString(e), Arrays.toString(a)));
    }

    public static void assertArrayEquals(boolean[] e, boolean[] a) { assertArrayEquals(null, e, a); }
    public static void assertArrayEquals(String m, boolean[] e, boolean[] a) {
        if (!Arrays.equals(e, a)) fail(withMessage(m, Arrays.toString(e), Arrays.toString(a)));
    }

    public static void assertNull(Object o) { assertNull(null, o); }
    public static void assertNull(String m, Object o) {
        if (o != null) fail(m == null ? "expected null but was:<" + o + ">" : m);
    }

    public static void assertNotNull(Object o) { assertNotNull(null, o); }
    public static void assertNotNull(String m, Object o) {
        if (o == null) fail(m == null ? "expected not null" : m);
    }
}
