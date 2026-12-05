package com.shoyuj.bond.schedule;

import com.shoyuj.bond.calendar.BusinessDayConvention;
import com.shoyuj.bond.calendar.HolidayCalendar;
import com.shoyuj.bond.calendar.HolidayCalendars;
import com.shoyuj.bond.calendar.SetHolidayCalendar;
import com.shoyuj.bond.daycount.ActActICMA;
import com.shoyuj.bond.daycount.Thirty360US;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class CalendarAndScheduleTest {

    @Test
    void businessDayConventions_handleWeekendsHolidaysAndMonthEnd() {
        // 2024-03-30 is Saturday, 2024-03-31 is Sunday, 2024-03-29 is Good Friday in India
        HolidayCalendar india = HolidayCalendars.india();

        LocalDate mar30 = LocalDate.of(2024, 3, 30);
        assertThat(BusinessDayConvention.UNADJUSTED.adjust(mar30, india)).isEqualTo(mar30);
        // 2024-03-31 is Sunday and 2024-04-01 is RBI Annual Bank Closing Day -> FOLLOWING moves to 2024-04-02
        assertThat(BusinessDayConvention.FOLLOWING.adjust(mar30, india)).isEqualTo(LocalDate.of(2024, 4, 2));
        // Modified following crosses month boundary -> goes back past Sunday, Saturday, Good Friday (Mar 29) -> Mar 28
        assertThat(BusinessDayConvention.MODIFIED_FOLLOWING.adjust(mar30, india)).isEqualTo(LocalDate.of(2024, 3, 28));
        assertThat(BusinessDayConvention.PRECEDING.adjust(mar30, india)).isEqualTo(LocalDate.of(2024, 3, 28));

        // US July 4 holiday
        HolidayCalendar us = HolidayCalendars.us();
        LocalDate july4_2024 = LocalDate.of(2024, 7, 4); // Thursday
        assertThat(us.isBusinessDay(july4_2024)).isFalse();
        assertThat(BusinessDayConvention.FOLLOWING.adjust(july4_2024, us)).isEqualTo(LocalDate.of(2024, 7, 5));
    }

    @Test
    void scheduleGenerator_preservesEndOfMonthAndSeparatesUnadjustedFromAdjusted() {
        HolidayCalendar cal = new SetHolidayCalendar("TEST", Set.of(LocalDate.of(2024, 8, 30)));
        // Maturity 2025-02-28 (EOM of Feb 2025) -> stepping back 6 months must hit 2024-08-31 (EOM of Aug)
        // 2024-08-31 is Saturday -> MODIFIED_FOLLOWING moves to Friday 2024-08-30 which is a holiday -> moves to 2024-08-29!
        List<CashFlow> flows = ScheduleGenerator.generate(
                LocalDate.of(2024, 2, 29),
                LocalDate.of(2025, 2, 28),
                100.0,
                0.06,
                Frequency.SEMI_ANNUAL,
                Thirty360US.INSTANCE,
                cal,
                BusinessDayConvention.MODIFIED_FOLLOWING
        );

        assertThat(flows).hasSize(2);

        CashFlow first = flows.get(0);
        assertThat(first.accrualStart()).isEqualTo(LocalDate.of(2024, 2, 29));
        assertThat(first.accrualEnd()).isEqualTo(LocalDate.of(2024, 8, 31));
        assertThat(first.paymentDate()).isEqualTo(LocalDate.of(2024, 8, 29));
        assertThat(first.couponAmount()).isCloseTo(3.0, within(1e-12));
        assertThat(first.principal()).isZero();

        CashFlow second = flows.get(1);
        assertThat(second.accrualStart()).isEqualTo(LocalDate.of(2024, 8, 31));
        assertThat(second.accrualEnd()).isEqualTo(LocalDate.of(2025, 2, 28));
        assertThat(second.paymentDate()).isEqualTo(LocalDate.of(2025, 2, 28));
        // Under 30/360 US (SIA): 2024-08-31 to 2025-02-28 has 178 days (D2 is only 30 if D1 is also end-of-Feb)
        assertThat(second.couponAmount()).isCloseTo(100.0 * 0.06 * (178.0 / 360.0), within(1e-12));
        assertThat(second.principal()).isCloseTo(100.0, within(1e-12));
    }

    @Test
    void scheduleGenerator_shortFirstStubWithIcmaReferencePeriod() {
        List<CashFlow> flows = ScheduleGenerator.generate(
                LocalDate.of(2024, 3, 15),
                LocalDate.of(2025, 7, 15),
                1000.0,
                0.08,
                Frequency.SEMI_ANNUAL,
                ActActICMA.forFrequency(2),
                HolidayCalendars.weekendsOnly(),
                BusinessDayConvention.UNADJUSTED
        );

        assertThat(flows).hasSize(3);
        CashFlow stub = flows.get(0);
        assertThat(stub.isStub()).isTrue();
        assertThat(stub.accrualStart()).isEqualTo(LocalDate.of(2024, 3, 15));
        assertThat(stub.accrualEnd()).isEqualTo(LocalDate.of(2024, 7, 15));
        assertThat(stub.refStart()).isEqualTo(LocalDate.of(2024, 1, 15));
        assertThat(stub.refEnd()).isEqualTo(LocalDate.of(2024, 7, 15));
        // 122 actual days out of 182 reference days * 0.5 * 80
        assertThat(stub.couponAmount()).isCloseTo(1000.0 * 0.08 * 0.5 * (122.0 / 182.0), within(1e-10));
    }

    @Test
    void scheduleGenerator_zeroCouponAndAmortizing() {
        List<CashFlow> zcb = ScheduleGenerator.generate(
                LocalDate.of(2024, 1, 1),
                LocalDate.of(2029, 1, 1),
                100.0,
                0.0,
                Frequency.ZERO_COUPON,
                Thirty360US.INSTANCE,
                HolidayCalendars.weekendsOnly(),
                BusinessDayConvention.UNADJUSTED,
                PrincipalType.ZERO_COUPON
        );
        assertThat(zcb).hasSize(1);
        assertThat(zcb.get(0).couponAmount()).isZero();
        assertThat(zcb.get(0).principal()).isEqualTo(100.0);

        List<CashFlow> amort = ScheduleGenerator.generate(
                LocalDate.of(2024, 1, 1),
                LocalDate.of(2026, 1, 1),
                100.0,
                0.10,
                Frequency.ANNUAL,
                Thirty360US.INSTANCE,
                HolidayCalendars.weekendsOnly(),
                BusinessDayConvention.UNADJUSTED,
                PrincipalType.AMORTIZING
        );
        assertThat(amort).hasSize(2);
        assertThat(amort.get(0).principal()).isCloseTo(50.0, within(1e-12));
        assertThat(amort.get(0).couponAmount()).isCloseTo(10.0, within(1e-12));
        assertThat(amort.get(1).principal()).isCloseTo(50.0, within(1e-12));
        assertThat(amort.get(1).couponAmount()).isCloseTo(5.0, within(1e-12));
    }

    @Test
    void holidayCalendars_coverLongTenorsThrough2060AndFailOutsideCoverage() {
        HolidayCalendar india = HolidayCalendars.india();
        HolidayCalendar us = HolidayCalendars.us();

        // 2035-08-15 is Indian Independence Day (covered within 2000-2060)
        assertThat(india.isHoliday(LocalDate.of(2035, 8, 15))).isTrue();
        assertThat(us.isHoliday(LocalDate.of(2045, 7, 4))).isTrue();

        // Outside [2000-01-01, 2060-12-31] must fail loudly instead of silently returning false
        assertThatThrownBy(() -> india.isHoliday(LocalDate.of(2065, 8, 15)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("outside calendar IN coverage");
        assertThatThrownBy(() -> us.isHoliday(LocalDate.of(1999, 12, 25)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("outside calendar US coverage");
    }
}
