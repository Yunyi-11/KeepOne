package com.may.phototidy;

import java.time.*;

/** Calendar-based intervals in the phone's local timezone; the upper bound is exclusive. */
final class ScanPeriod {
  final String key, label;
  final long startMillis, endMillis;

  private ScanPeriod(String key, String label, long start, long end) {
    this.key = key;
    this.label = label;
    this.startMillis = start;
    this.endMillis = end;
  }

  static ScanPeriod of(String key, LocalDate today, ZoneId zone) {
    if ("all".equals(key)) return new ScanPeriod(key, "全部时间", Long.MIN_VALUE, Long.MAX_VALUE);
    LocalDate start, end = today.plusDays(1);
    String label;
    switch (key) {
      case "month":
        start = today.withDayOfMonth(1);
        label = "本月";
        break;
      case "3months":
        start = today.minusMonths(3);
        label = "最近 3 个月";
        break;
      case "year":
        start = today.minusYears(1);
        label = "最近一年";
        break;
      default:
        int year = Integer.parseInt(key);
        if (year < 1900 || year > 9998) throw new IllegalArgumentException("年份超出范围");
        start = LocalDate.of(year, 1, 1);
        end = start.plusYears(1);
        label = year + " 年";
    }
    return new ScanPeriod(
        key,
        label,
        start.atStartOfDay(zone).toInstant().toEpochMilli(),
        end.atStartOfDay(zone).toInstant().toEpochMilli());
  }

  boolean contains(long date) {
    return date >= startMillis && date < endMillis;
  }
}
