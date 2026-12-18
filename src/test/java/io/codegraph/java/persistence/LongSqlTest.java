package io.codegraph.java.persistence;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** A very long string literal in SQL text must not overflow the stack of the pattern matcher. */
class LongSqlTest {
    @Test
    void longLiteralDoesNotOverflow() {
        StringBuilder sb = new StringBuilder("INSERT INTO big_table (a) VALUES ('");
        for (int i = 0; i < 400_000; i++) sb.append(i % 50 == 0 ? "''" : "x");
        sb.append("'); SELECT * FROM other_table;");
        String text = sb.toString();
        assertTrue(SqlTables.class.getDeclaredMethods().length > 0);
        Thread[] holder = new Thread[1];
        Throwable[] err = new Throwable[1];
        holder[0] = new Thread(null, () -> {
            try {
                java.lang.reflect.Field f = SqlTables.class.getDeclaredField("STRING_LITERAL");
                f.setAccessible(true);
                java.util.regex.Pattern p = (java.util.regex.Pattern) f.get(null);
                String out = p.matcher(text).replaceAll("''");
                if (out.length() > 200) throw new AssertionError("literal not removed: " + out.length());
            } catch (Throwable e) {
                err[0] = e;
            }
        }, "small-stack", 256 * 1024);
        holder[0].start();
        try { holder[0].join(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        assertTrue(err[0] == null, String.valueOf(err[0]));
    }
}
