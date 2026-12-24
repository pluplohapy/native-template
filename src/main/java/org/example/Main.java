package org.example;

public class Main {
    interface ExampleLibrary {
        double calculate(int a, double b, float c);

        long identity64(long value);

        @NativeName("ascii_length")
        long length(String text);
    }

    public static void main(String[] args) {
        String path = System.getProperty("example.library");
        System.out.println("Тестовая библиотека: " + path);

        ExampleLibrary library = Native.load(path, ExampleLibrary.class);
        System.out.println("calculate(2, 3.5, 4.0f) = " + library.calculate(2, 3.5, 4.0f));
        System.out.println("identity64(42) = " + library.identity64(42));
        System.out.println("length(\"Hello\") = " + library.length("Hello"));
    }
}
