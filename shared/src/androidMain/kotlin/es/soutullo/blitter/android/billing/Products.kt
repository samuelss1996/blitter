package es.soutullo.blitter.android.billing

/** What is sold in Google Play. The ids are the ones of the products there, so they cannot change. */
object Products {
    /** Bought once, they stay with the account. Any of them removes the ads. */
    val removingAds = listOf(
        "es.soutullo.blitter.product.removeads.basicmeal",
        "es.soutullo.blitter.product.removeads.soda",
        "es.soutullo.blitter.product.removeads",
        "es.soutullo.blitter.product.removeads.nicemeal",
        "es.soutullo.blitter.product.removeads.cry",
    )

    /** They give nothing, and they can be bought again. */
    val support = listOf(
        "es.soutullo.blitter.product.support.basicmeal",
        "es.soutullo.blitter.product.support.soda",
        "es.soutullo.blitter.product.support.coffee",
        "es.soutullo.blitter.product.support.nicemeal",
        "es.soutullo.blitter.product.support.cry",
    )
}
