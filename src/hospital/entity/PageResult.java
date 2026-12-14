package hospital.entity;

import java.util.Collections;
import java.util.List;

/**
 * 通用分页结果模型，适用于双库 LIMIT/OFFSET 分页查询。
 */
public record PageResult<T>(List<T> items, int page, int pageSize, int totalCount) {

    public PageResult {
        items = items == null ? List.of() : Collections.unmodifiableList(items);
        page = Math.max(1, page);
        pageSize = Math.max(1, pageSize);
        totalCount = Math.max(0, totalCount);
    }

    public int totalPages() {
        return totalCount == 0 ? 1 : (totalCount + pageSize - 1) / pageSize;
    }

    public boolean hasPrev() {
        return page > 1;
    }

    public boolean hasNext() {
        return page < totalPages();
    }

    public int fromRow() {
        return totalCount == 0 ? 0 : (page - 1) * pageSize + 1;
    }

    public int toRow() {
        return totalCount == 0 ? 0 : Math.min(totalCount, (page - 1) * pageSize + items.size());
    }
}
