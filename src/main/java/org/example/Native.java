package org.example;

import java.lang.foreign.Arena;
import java.lang.foreign.SymbolLookup;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

public final class Native {
    private Native() {
    }

    public static <T> T load(String library, Class<T> api) {
        if (api == null || !api.isInterface()) {
            throw new IllegalArgumentException("Ожидался Java-интерфейс: " + api);
        }

        SymbolLookup symbols = openLibrary(library);
        Map<Method, NativeFunction> functions = new HashMap<>();
        for (Method method : api.getMethods()) {
            if (Modifier.isAbstract(method.getModifiers())) {
                functions.put(method, new NativeFunction(library, symbols, method));
            }
        }

        InvocationHandler handler = (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> api.getName() + " [" + library + "]";
                    default -> throw new AssertionError(method);
                };
            }
            if (method.isDefault()) {
                return InvocationHandler.invokeDefault(proxy, method, args);
            }
            return functions.get(method).invoke(args);
        };

        Object proxy = Proxy.newProxyInstance(api.getClassLoader(), new Class<?>[]{api}, handler);
        return api.cast(proxy);
    }

    private static SymbolLookup openLibrary(String library) {
        try {
            return SymbolLookup.libraryLookup(library, Arena.ofAuto());
        } catch (IllegalArgumentException | UnsatisfiedLinkError e) {
            throw new IllegalArgumentException("Не удалось загрузить библиотеку " + library, e);
        }
    }
}