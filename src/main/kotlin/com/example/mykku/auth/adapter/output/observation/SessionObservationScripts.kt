package com.example.mykku.auth.adapter.output.observation

object SessionObservationScripts {

    private val COUNT_RECORD = """
        local records = redis.call('incr', KEYS[1])
        if redis.call('pttl', KEYS[1]) < 0 then redis.call('pexpire', KEYS[1], ARGV[1]) end
    """.trimIndent()

    val STARTED = COUNT_RECORD + "\n" + """
        if records > tonumber(ARGV[2]) then return records end
        redis.call('set', KEYS[2], ARGV[3], 'PX', ARGV[4])
        redis.call('set', KEYS[3], ARGV[3], 'PX', ARGV[5])
        redis.call('hset', KEYS[4], 'member', ARGV[6], 'startedAt', ARGV[7], 'refresh', ARGV[8])
        redis.call('pexpire', KEYS[4], ARGV[5])
        return records
    """.trimIndent()

    val REFRESHED = """
        local family = redis.call('get', KEYS[2])
        local tracked = 1
        if not family then
          family = ARGV[8]
          tracked = 0
        end
        local familyKey = ARGV[9] .. family
        local state = redis.call('hmget', familyKey, 'startedAt', 'refresh', 'loggedOutAt', 'rotatedAt')
        local change = redis.call('hmget', KEYS[5], 'changedAt', 'change', 'family')
    """.trimIndent() + "\n" + COUNT_RECORD + "\n" + """
        if records <= tonumber(ARGV[2]) then
          if tracked == 0 then redis.call('set', KEYS[2], family, 'PX', ARGV[4]) end
          redis.call('set', KEYS[3], family, 'PX', ARGV[3])
          redis.call('set', KEYS[4], family, 'PX', ARGV[4])
          if not state[1] then redis.call('hset', familyKey, 'member', ARGV[5], 'startedAt', ARGV[6]) end
          redis.call('hset', familyKey, 'refresh', ARGV[7], 'rotatedAt', ARGV[6])
          redis.call('pexpire', familyKey, ARGV[4])
        end
        return {tracked, family, state[1] or '', state[2] or '', state[3] or '',
          change[1] or '', change[2] or '', change[3] or '', records, state[4] or ''}
    """.trimIndent()

    val LOGGED_OUT = """
        local family = redis.call('get', KEYS[1])
        if not family then return '' end
        local familyKey = ARGV[3] .. family
        if redis.call('exists', familyKey) == 0 then return '' end
        redis.call('hset', familyKey, 'loggedOutAt', ARGV[4])
        return family
    """.trimIndent()

    val CREDENTIAL_CHANGED = COUNT_RECORD + "\n" + """
        if records > tonumber(ARGV[2]) then return records end
        local family = redis.call('get', KEYS[3]) or ''
        redis.call('hset', KEYS[2], 'changedAt', ARGV[3], 'change', ARGV[4], 'family', family)
        redis.call('pexpire', KEYS[2], ARGV[5])
        return records
    """.trimIndent()
}
