package com.may.phototidy;
import java.time.*;

public final class ScanPeriodTest {
  private static void check(boolean result,String label){if(!result)throw new AssertionError(label);System.out.println("PASS "+label);}
  public static void main(String[] args){
    ZoneId zone=ZoneId.of("Asia/Shanghai");LocalDate today=LocalDate.of(2026,11,18);
    ScanPeriod month=ScanPeriod.of("month",today,zone);
    check(month.startMillis==LocalDate.of(2026,11,1).atStartOfDay(zone).toInstant().toEpochMilli(),"current month starts at local midnight");
    check(month.contains(today.atTime(23,59,59).atZone(zone).toInstant().toEpochMilli()),"today is included");
    check(!month.contains(month.endMillis),"upper bound is exclusive");
    ScanPeriod quarter=ScanPeriod.of("3months",LocalDate.of(2024,5,31),zone);
    check(quarter.startMillis==LocalDate.of(2024,2,29).atStartOfDay(zone).toInstant().toEpochMilli(),"rolling quarter clamps leap month");
    ScanPeriod year=ScanPeriod.of("year",LocalDate.of(2024,2,29),zone);
    check(year.startMillis==LocalDate.of(2023,2,28).atStartOfDay(zone).toInstant().toEpochMilli(),"rolling year handles leap day");
    for(int y=2023;y<=2025;y++){
      ScanPeriod range=ScanPeriod.of(String.valueOf(y),today,zone);
      check(range.contains(LocalDate.of(y,12,31).atTime(23,59,59).atZone(zone).toInstant().toEpochMilli()),"fixed year includes December "+y);
      check(!range.contains(LocalDate.of(y+1,1,1).atStartOfDay(zone).toInstant().toEpochMilli()),"fixed year excludes next January "+y);
    }
    ZoneId dst=ZoneId.of("America/New_York");ScanPeriod march=ScanPeriod.of("month",LocalDate.of(2026,3,31),dst);
    check(march.endMillis-march.startMillis==31L*86400000-3600000,"DST uses calendar boundaries");
  }
}
