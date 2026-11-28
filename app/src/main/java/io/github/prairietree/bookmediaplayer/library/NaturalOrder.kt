package io.github.prairietree.bookmediaplayer.library

internal val naturalFilenameOrder = Comparator<String> { left, right ->
    var i = 0
    var j = 0
    var comparison = 0
    while (i < left.length && j < right.length && comparison == 0) {
        if (left[i] in '0'..'9' && right[j] in '0'..'9') {
            val leftEnd = left.indexOfFirstFrom(i) { it !in '0'..'9' }
            val rightEnd = right.indexOfFirstFrom(j) { it !in '0'..'9' }
            val leftNumber = left.substring(i, leftEnd).trimStart('0')
            val rightNumber = right.substring(j, rightEnd).trimStart('0')
            comparison = leftNumber.length.compareTo(rightNumber.length)
            if (comparison == 0) comparison = leftNumber.compareTo(rightNumber)
            i = leftEnd
            j = rightEnd
        } else {
            comparison = left[i].lowercaseChar().compareTo(right[j].lowercaseChar())
            i++
            j++
        }
    }
    if (comparison == 0) comparison = (left.length - i).compareTo(right.length - j)
    if (comparison == 0) comparison = left.compareTo(right)
    comparison
}

private inline fun String.indexOfFirstFrom(start: Int, predicate: (Char) -> Boolean): Int {
    var index = start
    while (index < length && !predicate(this[index])) index++
    return index
}
