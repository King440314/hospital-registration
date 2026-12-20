package com.hospital.common.stock;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RedisKeyTest {

    @Test
    void keyFormats() {
        assertThat(RedisKey.stock(1L)).isEqualTo("stock:schedule:1");
        assertThat(RedisKey.stockInit(1L)).isEqualTo("stock:init:1");
        assertThat(RedisKey.userHold(1L)).isEqualTo("user:hold:1");
        assertThat(RedisKey.ticket("abc")).isEqualTo("ticket:abc");
        assertThat(RedisKey.userDailyLimit(9L, "2026-12-20")).isEqualTo("limit:user:9:2026-12-20");
        assertThat(RedisKey.queue(3L)).isEqualTo("queue:3");
        assertThat(RedisKey.waitlist(3L)).isEqualTo("waitlist:3");
        assertThat(RedisKey.idem("k1")).isEqualTo("idem:k1");
        assertThat(RedisKey.orderSeq("20261220")).isEqualTo("order:seq:20261220");
    }
}
