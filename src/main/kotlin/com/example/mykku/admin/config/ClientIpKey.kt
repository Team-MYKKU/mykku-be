package com.example.mykku.admin.config

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

object ClientIpKey {

    private val IPV4 = Regex("^(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$")
    private val IPV6_LITERAL = Regex("^[0-9A-Fa-f:.]*:[0-9A-Fa-f:.]*$")
    private const val IPV6_PREFIX_BYTES = 8
    private const val IPV6_BYTES = 16
    private const val CGNAT_FIRST = 100
    private const val CGNAT_SECOND_MIN = 64
    private const val CGNAT_SECOND_MAX = 127
    private const val UNIQUE_LOCAL_MASK = 0xFE
    private const val UNIQUE_LOCAL = 0xFC

    fun of(remoteAddr: String?): String? {
        val address = parse(remoteAddr?.trim().orEmpty()) ?: return null
        if (isInternal(address)) {
            return null
        }
        if (address is Inet6Address) {
            val prefix = address.address.copyOf(IPV6_PREFIX_BYTES).copyOf(IPV6_BYTES)
            return InetAddress.getByAddress(prefix).hostAddress + "/64"
        }
        return address.hostAddress
    }

    /** 주소 문자열만 읽는다. 대괄호로 감싼 IPv6와 범위를 검사한 IPv4만 넘기므로 이름 조회(DNS)로 빠지지 않는다. */
    private fun parse(literal: String): InetAddress? = when {
        IPV4.matches(literal) -> InetAddress.getByAddress(literal.split('.').map { it.toInt().toByte() }.toByteArray())
        IPV6_LITERAL.matches(literal) -> runCatching { InetAddress.getByName("[$literal]") }.getOrNull()
        else -> null
    }

    private fun isInternal(address: InetAddress): Boolean {
        val local = address.isLoopbackAddress || address.isSiteLocalAddress ||
            address.isLinkLocalAddress || address.isAnyLocalAddress
        return local || isCarrierGrade(address) || isUniqueLocal(address)
    }

    private fun isCarrierGrade(address: InetAddress): Boolean {
        if (address !is Inet4Address) return false
        val bytes = address.address.map { it.toInt() and 0xFF }
        return bytes[0] == CGNAT_FIRST && bytes[1] in CGNAT_SECOND_MIN..CGNAT_SECOND_MAX
    }

    private fun isUniqueLocal(address: InetAddress): Boolean =
        address is Inet6Address && (address.address[0].toInt() and UNIQUE_LOCAL_MASK) == UNIQUE_LOCAL
}
