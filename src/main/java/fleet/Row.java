package fleet;

import java.util.List;
import java.util.ArrayList;
import java.util.Collections;

/** Строка результата: идентификатор, типизированные поля, подпись связи. */
public record Row(int id, List<Object> values, String related) {
    public Row { values = Collections.unmodifiableList(new ArrayList<>(values)); }
}
