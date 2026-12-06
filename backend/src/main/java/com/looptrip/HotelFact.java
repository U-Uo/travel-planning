package com.looptrip;

import java.math.BigDecimal;

public record HotelFact(String name, String city, String area, BigDecimal nightlyPrice, BigDecimal rating) {
}
