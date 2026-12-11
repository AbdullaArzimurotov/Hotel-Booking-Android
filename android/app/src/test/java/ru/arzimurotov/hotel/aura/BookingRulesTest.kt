package ru.arzimurotov.hotel.aura

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class BookingRulesTest {
    private val today = LocalDate.of(2028, 2, 28)
    private val q = AuraSearch(today)
    private val room = AuraRoom(1, "101", "DOUBLE", "Стандарт", 2, 4000.0, "", true)
    private val guest = AuraProfile(1,"Test","","GUEST")
    private val breakfast = AuraExtra("BREAKFAST","Завтрак","","",null,null,"",800.0,false,true)
    private val transfer = breakfast.copy(code="TRANSFER",price=2000.0)
    private fun quote(vararg items:AuraExtra) = BookingRules.total(room.nightlyPrice,q.nights,items.toList())

    @Test fun leapDay() = assertEquals(2L,q.nights)
    @Test fun arrivalToday() = assertTrue(BookingRules.valid(q,today))
    @Test fun pastArrival() = assertFalse(BookingRules.valid(q,today.plusDays(1)))
    @Test fun zeroNights() = assertFalse(BookingRules.valid(q.copy(to=today),today))
    @Test fun reversedInterval() = assertFalse(BookingRules.valid(q.copy(to=today.minusDays(1)),today))
    @Test fun noGuests() = assertFalse(BookingRules.valid(q.copy(guests=0),today))
    @Test fun invalidPrice() = assertFalse(BookingRules.valid(q.copy(maxPrice="9.123"),today))
    @Test fun capacity() = assertFalse(BookingRules.matches(room,q.copy(guests=3)))
    @Test fun wifi() = assertFalse(BookingRules.matches(room.copy(wifi=false),q.copy(wifi=true)))
    @Test fun category() = assertFalse(BookingRules.matches(room,q.copy(type="SUITE")))
    @Test fun exactLimit() = assertTrue(BookingRules.matches(room,q.copy(maxPrice="4000.00")))
    @Test fun belowLimit() = assertFalse(BookingRules.matches(room,q.copy(maxPrice="3999.99")))
    @Test fun baseRate() = assertEquals(8000.0,quote(),0.0)
    @Test fun breakfastPerNight() = assertEquals(9600.0,quote(breakfast),0.0)
    @Test fun singleTransfer() = assertEquals(10000.0,quote(transfer),0.0)
    @Test fun includedService() = assertEquals(8000.0,quote(breakfast.copy(included=true)),0.0)
    @Test fun disabledService() = assertEquals(8000.0,quote(transfer.copy(enabled=false)),0.0)
    @Test fun repeatedService() = assertEquals(10000.0,quote(transfer,transfer),0.0)
    @Test fun combinedPrice() = assertEquals(11600.25,quote(breakfast,transfer,transfer.copy(code="SPA",price=0.25)),0.0)
    @Test fun kopecks() = assertEquals(0.30,BookingRules.total(0.1,3, emptyList()),0.0)
    @Test(expected=IllegalArgumentException::class) fun rejectZeroStay() { BookingRules.total(1.0,0,emptyList()) }
    @Test fun pickupDayBefore() = assertTrue(BookingRules.pickupAllowed("2028-02-27T23:15",q))
    @Test fun invalidPickup() = assertFalse(BookingRules.pickupAllowed("2028-02-30T25:00",q))
    @Test fun latePickup() = assertFalse(BookingRules.pickupAllowed("2028-03-02T10:00",q))
    @Test fun retry() = assertEquals("k",BookingRules.requestKey("a","a","k"))
    @Test fun changedOrder() = assertNotEquals("k",BookingRules.requestKey("a","b","k"))
    @Test fun guestCannotAdminister() = assertFalse(BookingRules.admin(guest))
    @Test fun administrator() = assertTrue(BookingRules.admin(guest.copy(role="ADMIN")))
    @Test fun cancellation() = assertTrue(BookingRules.cancellable("CONFIRMED"))
    @Test fun occupied() = assertFalse(BookingRules.cancellable("CHECKED_IN"))
    @Test fun archive() = assertTrue(BookingRules.historical("CANCELLED"))
    @Test fun transientFailure() {
        val result=BookingRules.afterError(AuraState(profile=guest),null,"offline")
        assertSame(guest,result.profile)
        assertFalse(result.connected)
    }
    @Test fun expiredSession() {
        val result=BookingRules.afterError(AuraState(profile=guest,adminRows=listOf(mapOf("id" to "1"))),401,"expired")
        assertNull(result.profile)
        assertTrue(result.adminRows.isEmpty())
    }
    @Test fun forbiddenKeepsSession() = assertSame(guest, BookingRules.afterError(AuraState(profile=guest),403,"denied").profile)
}
