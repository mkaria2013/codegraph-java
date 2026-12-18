package versions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class Java8Style {
    interface Visitor {
        void visit(String name);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public List sortRaw(List names) {
        List copy = new ArrayList(names);
        Collections.sort(copy, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return a.length() - b.length();
            }
        });
        return copy;
    }

    public void walk(List<String> names, Visitor visitor) {
        for (String n : names) {
            visitor.visit(n);
        }
    }

    public int count(List<String> names) {
        final int[] total = {0};
        walk(names, new Visitor() {
            @Override
            public void visit(String name) {
                total[0]++;
            }
        });
        return total[0];
    }
}
