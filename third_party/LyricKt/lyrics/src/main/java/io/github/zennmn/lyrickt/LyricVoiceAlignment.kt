package io.github.zennmn.lyrickt

/** Keeps two identified singers on fixed sides across languages and timing modes. */
internal fun alignLyricVoices(song: LyricSong): List<LyricLine> {
    if (song.timing == "None") return song.lines
    val ids = song.lines.map { (it.agent ?: it.main.agent)?.takeIf { id -> id.isNotEmpty() && id.none(Char::isWhitespace) } }
    val singers = ids.filterNotNull().filter { song.agents[it]?.type != "group" }.distinct()
    if (singers.size != 2) return song.lines
    val (first, second) = singers
    val right = if (song.agents[first]?.type == "other" && song.agents[second]?.type != "other") first else second
    return song.lines.mapIndexed { i, line ->
        val singer = ids[i]
        if (singer !in singers) line else line.copy(duetRightAligned = singer == right, narrow = true)
    }
}
