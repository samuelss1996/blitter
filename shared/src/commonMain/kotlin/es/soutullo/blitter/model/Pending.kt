package es.soutullo.blitter.model

/**
 * What is still to be split, with its part of the charges and the tip, or null when nothing is. While there is something, nothing can be
 * shared: neither the whole bill nor the part of one person, which would still change.
 */
val Split.toSplit: Long? get() = if (pending > 0) missing else null
