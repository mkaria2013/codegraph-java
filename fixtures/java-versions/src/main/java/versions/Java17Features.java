package versions;

public class Java17Features {
    public sealed interface Shape permits Circle, Square {
    }

    public record Circle(double radius) implements Shape {
    }

    public record Square(double side) implements Shape {
    }

    public double area(Shape shape) {
        return switch (shape) {
            case Circle c -> Math.PI * c.radius() * c.radius();
            case Square s -> s.side() * s.side();
        };
    }

    public String banner() {
        var text = """
            Hello,
              text block.
            """;
        return text.strip();
    }

    public String describe(Shape shape) {
        var kind = shape instanceof Circle ? "circle" : "square";
        return kind + " " + area(shape);
    }
}
