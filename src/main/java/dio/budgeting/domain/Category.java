package dio.budgeting.domain;

import java.util.Arrays;
import java.util.List;

public enum Category {
    GROCERIES("Mercado"),
    PHARMA("Farmácia"),
    AUTO("Automóvel"),
    OTHER("Outros");

    private final String label;

    Category(String label) {
        this.label = label;
    }

    public static String allowedNamesInPortuguese() {
        return joinInPortuguese(Arrays.stream(values()).map(Enum::name).toList());
    }

    public static String labelsInPortuguese() {
        return joinInPortuguese(Arrays.stream(values()).map(category -> category.label).toList());
    }

    private static String joinInPortuguese(List<String> names) {
        if (names.size() == 1) {
            return names.getFirst();
        }
        return String.join(", ", names.subList(0, names.size() - 1)) + " ou " + names.getLast();
    }
}
