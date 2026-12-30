package es.soutullo.blitter.app

import es.soutullo.blitter.model.Bill

/** Whether [bill] is found by [query]: by its name or by the name of someone in it, as they are seen. Without accents or capitals. */
fun App.finds(bill: Bill, query: String): Boolean {
    val q = plain(query).trim()
    return q.isEmpty() || q in plain(nameOf(bill)) || bill.people.any { q in plain(nameOf(it)) }
}
