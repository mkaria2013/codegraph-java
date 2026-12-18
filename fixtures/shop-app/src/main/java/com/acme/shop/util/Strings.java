package com.acme.shop.util;

import java.util.ArrayList;
import java.util.List;

public final class Strings {
    private Strings() {
    }

    public static String join(String sep, String... parts) {
        return String.join(sep, parts);
    }

    public static <T> List<T> blank(int size) {
        return new ArrayList<>(size);
    }
}
