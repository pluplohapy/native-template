package org.example;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

final class NativeFunction {
    private final MethodHandle handle;
    private final List<Integer> stringParameters = new ArrayList<>();

    NativeFunction(String library, SymbolLookup symbols, Method method) {
        Class<?>[] types = method.getParameterTypes();
        ValueLayout[] parameters = new ValueLayout[types.length];
        for (int i = 0; i < types.length; i++) {
            if (types[i] == String.class) {
                parameters[i] = ValueLayout.ADDRESS;
                stringParameters.add(i);
            } else {
                parameters[i] = numericLayout(types[i], method);
            }
        }

        Class<?> result = method.getReturnType();
        FunctionDescriptor signature = result == void.class
                ? FunctionDescriptor.ofVoid(parameters)
                : FunctionDescriptor.of(numericLayout(result, method), parameters);

        NativeName annotation = method.getAnnotation(NativeName.class);
        String name = annotation == null ? method.getName() : annotation.value();
        var address = symbols.find(name).orElseThrow(() -> new IllegalArgumentException(
                "Функция '" + name + "' не найдена в " + library + " для метода " + method));
        handle = Linker.nativeLinker().downcallHandle(address, signature);
    }

    private static ValueLayout numericLayout(Class<?> type, Method method) {
        if (type == int.class) return ValueLayout.JAVA_INT;
        if (type == long.class) return ValueLayout.JAVA_LONG;
        if (type == float.class) return ValueLayout.JAVA_FLOAT;
        if (type == double.class) return ValueLayout.JAVA_DOUBLE;
        throw new IllegalArgumentException("Неподдерживаемый тип " + type.getTypeName() + " в методе " + method);
    }

    Object invoke(Object[] args) throws Throwable {
        if (stringParameters.isEmpty()) {
            return handle.invokeWithArguments(args);
        }

        // Указатели на строки действительны только до возврата из нативной функции.
        try (Arena arena = Arena.ofConfined()) {
            Object[] converted = args.clone();
            for (int i : stringParameters) {
                String text = (String) args[i];
                if (text == null || text.chars().anyMatch(c -> c == 0 || c > 127)) {
                    throw new IllegalArgumentException(
                            "Аргумент " + (i + 1) + ": ожидается ASCII-строка без нулевых символов");
                }
                converted[i] = arena.allocateFrom(text);
            }
            return handle.invokeWithArguments(converted);
        }
    }
}
