package org.example;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class NativeFunction {
    private final MethodHandle handle;
    private final List<Integer> stringParameters = new ArrayList<>();
    private static final Map<Class<?>, ValueLayout> CLASS_TO_LAYAOUT = Map.of(
            int.class, ValueLayout.JAVA_INT,
            long.class, ValueLayout.JAVA_LONG,
            double.class, ValueLayout.JAVA_DOUBLE,
            float.class, ValueLayout.JAVA_FLOAT
            );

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
        ValueLayout layout = CLASS_TO_LAYAOUT.get(type);
        if (layout == null) {
            throw new IllegalArgumentException("Неподдерживаемый тип " + type.getTypeName() + " в методе " + method);
        }
        return layout;
    }

    Object invoke(Object[] args) throws Throwable {
        if (stringParameters.isEmpty()) {
            return handle.invokeWithArguments(args);
        }

        try (Arena arena = Arena.ofConfined()) {
            Object[] converted = args.clone();
            for (int i : stringParameters) {
                String text = (String) args[i];
                validateString(text);
                converted[i] = arena.allocateFrom(text);
            }
            return handle.invokeWithArguments(converted);
        }
    }

    private static void validateString(String text) {
        if (text == null) {
            throw new IllegalArgumentException("Строка не может быть null");
        }

        if (text.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Строка содержит нулевой символ");
        }

        if (!StandardCharsets.US_ASCII.newEncoder().canEncode(text)) {
            throw new IllegalArgumentException("Строка содержит не-ASCII символы");
        }
    }
}
