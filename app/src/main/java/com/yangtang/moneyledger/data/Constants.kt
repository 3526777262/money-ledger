package com.yangtang.moneyledger.data

const val PKG_WECHAT = "com.tencent.mm"
const val PKG_ALIPAY = "com.eg.android.AlipayGphone"

val BANKS = linkedMapOf(
    "CMB" to "招商银行",
    "ICBC" to "工商银行",
    "BOC" to "中国银行",
    "CITIC" to "中信银行",
    "BOCOM" to "交通银行",
    "OTHER" to "其他银行"
)

val FIAT_CURRENCIES = listOf("CNY", "USD", "JPY", "EUR", "HKD", "GBP", "AUD", "CAD", "SGD", "KRW")

val COIN_SYMBOLS = listOf("USDT", "USDC", "BTC", "ETH", "DAI", "BNB", "SOL", "TRX")

val COIN_IDS = mapOf(
    "USDT" to "tether",
    "USDC" to "usd-coin",
    "BTC" to "bitcoin",
    "ETH" to "ethereum",
    "DAI" to "dai",
    "BNB" to "binancecoin",
    "SOL" to "solana",
    "TRX" to "tron"
)

fun currencySymbol(currency: String): String = when (currency) {
    "CNY" -> "¥"
    "USD" -> "$"
    "JPY" -> "JP¥"
    "EUR" -> "€"
    "HKD" -> "HK$"
    "GBP" -> "£"
    else -> ""
}