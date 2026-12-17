package org.example;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class NativeTest {
    private static final String EXAMPLE = System.getProperty("example.library");
    private static final boolean MAC = System.getProperty("os.name").startsWith("Mac");
    private static final String LIBC = MAC ? "/usr/lib/libSystem.B.dylib" : "libc.so.6";
    private static final String LIBM = MAC ? "/usr/lib/libm.dylib" : "libm.so.6";

    interface Example {
        double calculate(int a, double b, float c);
        long identity64(long value);
        float half(float value);

        @NativeName("store_value")
        void store(int value);

        @NativeName("read_value")
        int read();

        @NativeName("ascii_length")
        long length(String text);
    }

    interface MathLibrary {
        double sqrt(double value);
        double pow(double base, double exponent);
        double hypot(double x, double y);
    }

    interface StandardLibrary {
        @NativeName("abs")
        int absoluteValue(int value);

        int getpid();
        int strcmp(String left, String right);
    }

    @Test
    void mapsNumericTypesAndMixedArguments() {
        Example example = Native.load(EXAMPLE, Example.class);
        assertEquals(16.0, example.calculate(2, 3.5, 4.0f));
        assertEquals(5_000_000_000L, example.identity64(5_000_000_000L));
        assertEquals(Long.MIN_VALUE, example.identity64(Long.MIN_VALUE));
        assertEquals(-1.25f, example.half(-2.5f));
    }

    @Test
    void mapsVoidAndZeroArguments() {
        Example example = Native.load(EXAMPLE, Example.class);
        example.store(42);
        assertEquals(42, example.read());
        example.store(-123);
        assertEquals(-123, example.read());
    }

    @Test
    void interleavesSystemAndExampleLibraries() {
        MathLibrary math = Native.load(LIBM, MathLibrary.class);
        StandardLibrary libc = Native.load(LIBC, StandardLibrary.class);
        Example example = Native.load(EXAMPLE, Example.class);

        assertEquals(4.0, math.sqrt(16));
        assertEquals(42, libc.absoluteValue(-42));
        assertEquals(-1L, example.identity64(-1L));
        assertEquals(1024.0, math.pow(2, 10));
        assertEquals(ProcessHandle.current().pid(), libc.getpid());
        assertEquals(5.0, math.hypot(3, 4));
    }

    @Test
    void passesAsciiStringsAndRejectsInvalidInputBeforeTheCall() {
        Example example = Native.load(EXAMPLE, Example.class);
        assertEquals(5L, example.length("Hello"));
        assertEquals(0L, example.length(""));
        assertThrows(IllegalArgumentException.class, () -> example.length("a\0b"));
        assertThrows(IllegalArgumentException.class, () -> example.length("Привет"));
        assertThrows(IllegalArgumentException.class, () -> example.length(null));
        assertEquals(2L, example.length("\n\u007f"));
    }

    @Test
    void passesMultipleStringsFromDifferentThreads() {
        StandardLibrary libc = Native.load(LIBC, StandardLibrary.class);
        assertEquals(0, libc.strcmp("abc", "abc"));
        assertThrows(IllegalArgumentException.class, () -> libc.strcmp("abc", "a\0c"));
        assertTrue(CompletableFuture.supplyAsync(() -> libc.strcmp("abc", "abd")).join() < 0);
    }

    @Test
    void keepsJavaMethodsOnTheProxy() {
        interface Extended extends Example {
            default float quarter(float value) {
                return half(half(value));
            }

            static String description() {
                return "example";
            }

            @Override
            String toString();
        }

        Extended proxy = Native.load(EXAMPLE, Extended.class);
        assertEquals(2.0f, proxy.quarter(8.0f));
        assertTrue(proxy.equals(proxy));
        assertNotEquals(proxy, Native.load(EXAMPLE, Extended.class));
        assertEquals(System.identityHashCode(proxy), proxy.hashCode());
        assertTrue(proxy.toString().contains(EXAMPLE));
    }

    @Test
    void reportsMissingLibrary() {
        String missing = EXAMPLE + ".missing";
        var error = assertThrows(IllegalArgumentException.class, () -> Native.load(missing, Example.class));
        assertTrue(error.getMessage().contains(missing));
    }

    @Test
    void reportsMissingSymbolDuringLoad() {
        interface Missing {
            @NativeName("no_such_export")
            int unknown();
        }

        var error = assertThrows(IllegalArgumentException.class, () -> Native.load(EXAMPLE, Missing.class));
        assertTrue(error.getMessage().contains("no_such_export"));
        assertTrue(error.getMessage().contains("unknown"));
    }

    @Test
    void rejectsUnsupportedParametersAndReturnsDuringLoad() {
        interface BadParameter {
            long identity64(boolean value);
        }
        interface BadReturn {
            String read_value();
        }

        var parameter = assertThrows(IllegalArgumentException.class, () -> Native.load(EXAMPLE, BadParameter.class));
        assertTrue(parameter.getMessage().contains("boolean"));
        var result = assertThrows(IllegalArgumentException.class, () -> Native.load(EXAMPLE, BadReturn.class));
        assertTrue(result.getMessage().contains("String"));
        assertThrows(IllegalArgumentException.class, () -> Native.load(EXAMPLE, Main.class));
    }
}
