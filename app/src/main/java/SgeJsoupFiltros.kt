package br.to.seduc.sgediariowidget

import org.jsoup.nodes.Element
import org.jsoup.select.Elements

/**
 * Filtra um Elements com a extensão de coleção do Kotlin.
 * Retorna List<Element>; use [filterToElements] quando o resultado precisar continuar sendo Elements.
 */
fun Elements.filterKotlin(predicate: (Element) -> Boolean): List<Element> =
    this.toList().filter(predicate)

/** Mesmo filtro, mantendo o tipo Elements (útil para encadear chamadas do Jsoup). */
fun Elements.filterToElements(predicate: (Element) -> Boolean): Elements =
    Elements(this.toList().filter(predicate))

/** Mapeamento com a extensão de coleção do Kotlin. */
fun <R> Elements.mapKotlin(transform: (Element) -> R): List<R> =
    this.toList().map(transform)
