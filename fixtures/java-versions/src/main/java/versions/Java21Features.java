package versions;

public class Java21Features {
    public record Point(int x, int y) {
    }

    public record Line(Point from, Point to) {
    }

    public int sumCorners(Object o) {
        if (o instanceof Line(Point(int x1, int y1), Point(int x2, int y2))) {
            return x1 + y1 + x2 + y2;
        }
        return 0;
    }

    public String kind(Object o) {
        return switch (o) {
            case Point(int x, int y) when x == y -> "diagonal";
            case Point p -> "point";
            case String s -> "text " + s.length();
            case null -> "none";
            default -> "other";
        };
    }

    public String report(Object o) {
        return kind(o) + " " + sumCorners(o);
    }
}
