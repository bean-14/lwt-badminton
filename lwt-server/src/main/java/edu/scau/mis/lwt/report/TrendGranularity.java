package edu.scau.mis.lwt.report;

import edu.scau.mis.lwt.common.exception.BusinessException;

import java.util.Locale;

/**
 * 趋势汇总粒度：按周（自然周，周一~周日）、按月（自然月）、按季（自然季度）、按日（仅导出/兼容）。
 */
public enum TrendGranularity {

    WEEK("week", "按周", "周"),
    MONTH("month", "按月", "月"),
    QUARTER("quarter", "按季", "季"),
    DAY("day", "按日", "天");

    private final String code;
    private final String label;
    private final String unit;

    TrendGranularity(String code, String label, String unit) {
        this.code = code;
        this.label = label;
        this.unit = unit;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public String getUnit() {
        return unit;
    }

    /** 解析请求参数；未知值返回 400 中文提示 */
    public static TrendGranularity fromCode(String code) {
        if (code != null) {
            String normalized = code.trim().toLowerCase(Locale.ROOT);
            for (TrendGranularity g : values()) {
                if (g.code.equals(normalized)) {
                    return g;
                }
            }
        }
        throw new BusinessException(400, "granularity 只能为 week、month、quarter、day");
    }
}
