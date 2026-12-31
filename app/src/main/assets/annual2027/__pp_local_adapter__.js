/* PixelPlayer local playback payload -> annual report data shape.
   Input: AnnualReportPayload produced by AnnualReportEngine from on-device playback records. */
(function () {
  'use strict';

  var COVER_FALLBACKS = [
    '/assets/report/cover/gallery/cover-01.png',
    '/assets/report/cover/gallery/cover-02.png',
    '/assets/report/cover/gallery/cover-03.png',
    '/assets/report/cover/gallery/cover-04.png',
    '/assets/report/cover/gallery/cover-05.png',
    '/assets/report/cover/gallery/cover-06.png',
    '/assets/report/cover/gallery/cover-07.png',
    '/assets/report/cover/gallery/cover-08.png'
  ];

  function str(v, d) { return typeof v === 'string' && v ? v : (d || ''); }
  function num(v, d) { return typeof v === 'number' && isFinite(v) ? v : (d || 0); }
  function round(v) { return Math.round(v || 0); }
  function clamp(v, a, b) { return Math.max(a, Math.min(b, v)); }
  function hash(strv, base) {
    var h = 2166136261;
    var s = String(strv || '');
    for (var i = 0; i < s.length; i++) { h ^= s.charCodeAt(i); h = Math.imul(h, 16777619); }
    return (base || 1000) + (Math.abs(h) % 80000);
  }
  function coverOf(url, i) {
    var u = str(url, '');
    if (u) return u;
    return COVER_FALLBACKS[Math.abs(i || 0) % COVER_FALLBACKS.length];
  }
  function arr(v) { return Array.isArray(v) ? v : []; }
  function findArtist(payload, name) {
    var list = arr(payload.topArtists);
    for (var i = 0; i < list.length; i++) if (list[i] && list[i].name === name) return list[i];
    return null;
  }
  function findTopSongFor(payload, title, artist) {
    var list = arr(payload.topSongs);
    for (var i = 0; i < list.length; i++) {
      var s = list[i];
      if (s && s.title === title && (!artist || s.artist === artist)) return s;
    }
    for (var j = 0; j < list.length; j++) if (list[j] && list[j].title === title) return list[j];
    return null;
  }

  function build(payload) {
    payload = payload || {};
    var year = num(payload.year, new Date().getFullYear());
    var totalPlays = num(payload.totalPlays, 0);
    var totalHours = num(payload.totalHours, 0);
    var totalSeconds = round(totalHours * 3600);
    var activeDays = num(payload.activeDays, 0);
    var uniqueSongs = num(payload.uniqueSongs, 0);
    var uniqueArtists = num(payload.uniqueArtists, 0);
    var uniqueAlbums = num(payload.uniqueAlbums, 0);
    var topSongs = arr(payload.topSongs);
    if (!topSongs.length && payload.topSong) topSongs = [payload.topSong];
    var topSong = topSongs[0] || payload.topSong || null;
    var topArtists = arr(payload.topArtists);
    var topAlbums = arr(payload.topAlbums);
    if (!topAlbums.length && payload.topAlbum) {
      topAlbums = [{ album: payload.topAlbum, artist: topSong ? topSong.artist : '', artworkUrl: topSong ? topSong.artworkUrl : '', plays: topSong ? topSong.plays : 0, hours: totalHours }];
    }
    var topArtist = topArtists[0] || { name: topSong ? topSong.artist : '', plays: 0, hours: 0, artworkUrl: topSong ? topSong.artworkUrl : '' };
    var monthly = arr(payload.monthly);
    var hours = arr(payload.hours);
    var ai = payload.ai || null;
    var aiKeywords = ai && arr(ai.keywords).length ? arr(ai.keywords) : [];
    var keywords = arr(payload.keywords).length ? arr(payload.keywords) : aiKeywords;
    var caption = ai && str(ai.headline) ? str(ai.headline) : '';
    var summary = ai && str(ai.summary) ? str(ai.summary) : '';

    function artistCover(name) {
      var a = findArtist(payload, name);
      if (a && a.artworkUrl) return a.artworkUrl;
      var s = findTopSongFor(payload, '', name);
      return coverOf(s && s.artworkUrl, name ? hash(name) : 0);
    }
    function artistId(name) { return hash('artist:' + name, 1000); }
    function albumId(name) { return hash('album:' + name, 3000); }
    function songId(s) {
      var id = s && (s.songId || s.id);
      if (typeof id === 'number' && isFinite(id)) return Math.abs(id) || hash(s.title + s.artist, 2000);
      if (typeof id === 'string' && /^\d+$/.test(id)) return Number(id);
      return hash((s && (s.title + '|' + s.artist)) || '', 2000);
    }

    function songDto(s, rank) {
      s = s || {};
      var title = str(s.title || s.songName, '—');
      var artist = str(s.artist || s.singerName, '未知歌手');
      var album = str(s.subtitle || s.albumName || s.album, '');
      var plays = num(s.plays || s.playCnt || s.playCount, 0);
      var cover = coverOf(s.artworkUrl || s.coverUrl, rank || 0);
      var sid = songId(s);
      var aid = artistId(artist);
      var alid = albumId(album || title);
      var aCover = artistCover(artist);
      return {
        songID: sid, songId: sid, id: sid,
        songName: title, singerName: artist,
        singerID: aid, singerId: aid, artistId: aid,
        albumName: album, albumID: alid, albumId: alid,
        coverUrl: cover, songCoverUrl: cover, songPicUrl: cover, songCoverPicUrl: cover, picUrl: cover,
        singerCoverUrl: aCover, singerPicUrl: aCover,
        playCnt: plays, playCount: plays, playNum: plays,
        duration: 240, rank: (rank || 0) + 1, sameUnt: plays,
        playDays: num(s.playDays, Math.max(1, Math.min(activeDays || plays, round(plays * 0.4))))
      };
    }

    function artistDto(a, rank) {
      a = a || {};
      var name = str(a.name, '未知歌手');
      var aid = artistId(name);
      var cover = coverOf(a.artworkUrl, rank);
      var plays = num(a.plays, 0);
      var hoursVal = num(a.hours, 0);
      return {
        singerID: aid, singerId: aid, artistId: aid, id: aid,
        singerName: name,
        coverUrl: cover, singerCoverUrl: cover, singerPicUrl: cover, picUrl: cover, avaUrl: cover,
        totalPlayCnt: plays, playCnt: plays, playCount: plays,
        playDuration: round(hoursVal * 3600), playDays: num(a.playDays, activeDays), rank: (rank || 0) + 1,
        isFollow: false, follow: false,
        companionDays: num(a.playDays, activeDays), listenDays: num(a.playDays, activeDays), totalPlayDays: num(a.playDays, activeDays),
        playCnt25: plays
      };
    }

    function albumDto(a, rank) {
      a = a || {};
      var name = str(a.album, '—');
      var artist = str(a.artist, '未知歌手');
      var cover = coverOf(a.artworkUrl, rank);
      var alid = albumId(name);
      var aid = artistId(artist);
      var plays = num(a.plays, 0);
      return {
        albumID: alid, albumId: alid, albumName: name,
        singerName: artist, singerID: aid, singerId: aid, artistId: aid,
        albumCoverID: cover, albumPicUrl: cover, coverUrl: cover, picUrl: cover,
        playCnt: plays, playCount: plays,
        playDayNum: num(a.playDays, Math.max(1, Math.round(activeDays * 0.6))), playDays: num(a.playDays, Math.max(1, Math.round(activeDays * 0.6))),
        playDuration: round(num(a.hours, 0) * 3600), rank: (rank || 0) + 1,
        releaseDate: year + '-01-01', company: '', songCount: 0, favoriteAlbum: {}
      };
    }

    var songDtos = topSongs.map(function (s, i) { return songDto(s, i); });
    var artistDtos = topArtists.map(function (a, i) { return artistDto(a, i); });
    var albumDtos = topAlbums.map(function (a, i) { return albumDto(a, i); });
    var mainSong = songDtos[0] || songDto({ title: '—', artist: '—' }, 0);

    // Monthly totals & season ratios
    var monthlySum = 0;
    for (var mi = 0; mi < 12; mi++) monthlySum += num(monthly[mi], 0);
    var seasonMonths = { spring: [2, 3, 4], summer: [5, 6, 7], autumn: [8, 9, 10], winter: [11, 0, 1] };
    var seasonLabels = { spring: '春', summer: '夏', autumn: '秋', winter: '冬' };
    var seasonCount = {};
    var seasonTotal = 0;
    Object.keys(seasonMonths).forEach(function (key) {
      var cnt = 0;
      seasonMonths[key].forEach(function (m) { cnt += num(monthly[m], 0); });
      seasonCount[key] = cnt;
      seasonTotal += cnt;
    });
    if (!seasonTotal) seasonTotal = 1;
    var seasonRatio = {};
    Object.keys(seasonMonths).forEach(function (key) { seasonRatio[key] = Math.round(seasonCount[key] * 100 / seasonTotal); });

    var seasonsListen = {};
    var seasonList = arr(payload.seasons);
    Object.keys(seasonMonths).forEach(function (key, idx) {
      var label = seasonLabels[key];
      var item = null;
      for (var i = 0; i < seasonList.length; i++) if (seasonList[i] && seasonList[i].name === label) item = seasonList[i];
      var title = item ? str(item.song, '—') : '—';
      var artist = item ? str(item.artist, '还没有记录') : '还没有记录';
      if (title === '—') artist = '还没有记录';
      var matched = findTopSongFor(payload, title, artist);
      var dto = songDto(matched || { title: title, artist: artist, plays: item ? item.plays : 0 }, idx);
      var ratio = seasonRatio[key];
      dto.ratio = ratio;
      dto.seasonRatio = ratio;
      dto.listenDays = Math.max(1, Math.round(activeDays * ratio / 100));
      dto.playDays = dto.listenDays;
      dto.playDuration = round(totalSeconds * ratio / 100);
      dto.playCnt = item ? num(item.plays, 0) : dto.playCnt;
      dto.playCount = dto.playCnt;
      dto.playNum = dto.playCnt;
      seasonsListen[key] = dto;
    });

    // Continuous days
    var streak = num(payload.longestStreakDays, 0);
    var exceed = clamp(Math.round(activeDays * 100 / 365), 1, 99);
    var continuousDTO = {
      continuousDay: streak, continuousListenDays: streak, continuousPlayDays: streak, playDayNum: activeDays,
      exceedPercentage: exceed, continuousListenPercent: exceed,
      albumCoverID: mainSong.coverUrl,
      albumPicList: albumDtos.slice(0, 3).map(function (a) { return a.coverUrl; }),
      startDate: year + '-01-01', endDate: year + '-12-31'
    };

    // Listening periods from hours histogram
    var periodDefs = [
      { code: '早晨', start: 5, end: 8, labels: [5, 6, 7] },
      { code: '上午', start: 8, end: 11, labels: [8, 9, 10] },
      { code: '中午', start: 11, end: 14, labels: [11, 12, 13] },
      { code: '下午', start: 14, end: 18, labels: [14, 15, 16, 17] },
      { code: '晚上', start: 18, end: 22, labels: [18, 19, 20, 21] },
      { code: '深夜', start: 22, end: 5, labels: [22, 23, 0, 1, 2, 3, 4] }
    ];
    var hourSum = 0;
    for (var hi = 0; hi < 24; hi++) hourSum += num(hours[hi], 0);
    if (!hourSum) hourSum = 1;
    var periods = [];
    var topPeriodIdx = 0;
    var topPeriodCount = -1;
    periodDefs.forEach(function (def, i) {
      var cnt = 0;
      def.labels.forEach(function (h) { cnt += num(hours[h], 0); });
      if (cnt > topPeriodCount) { topPeriodCount = cnt; topPeriodIdx = i; }
      periods.push({ def: def, count: cnt });
    });
    var periodInfo = periods.map(function (p, i) {
      var dur = round(totalSeconds * p.count / hourSum);
      return {
        periodCode: p.def.code, periodKey: p.def.code, key: p.def.code, periodName: p.def.code, name: p.def.code,
        duration: dur, rank: i === topPeriodIdx ? 1 : null, startHour: p.def.start, endHour: p.def.end,
        songDto: mainSong, songName: mainSong.songName, singerName: mainSong.singerName, coverUrl: mainSong.coverUrl
      };
    });
    var topPeriod = periodInfo[topPeriodIdx] || periodInfo[0];
    var favoriteHour = num(payload.peakHour, 0);
    var listenTimePeriod = {
      periodInfo: periodInfo, periods: periodInfo, periodList: periodInfo,
      songDto: mainSong, startHour: topPeriod.startHour, endHour: topPeriod.endHour, favoriteHour: favoriteHour,
      periodCode: topPeriod.periodCode, periodName: topPeriod.periodName, duration: topPeriod.duration
    };

    // Monthly details
    var monthPlayInfo = [];
    var maxMonth = 0, maxMonthValue = -1, maxMonthArtist = topArtist;
    for (var m = 0; m < 12; m++) {
      var mc = num(monthly[m], 0);
      if (mc > maxMonthValue) { maxMonthValue = mc; maxMonth = m + 1; }
      monthPlayInfo.push({
        monthID: m + 1, month: m + 1,
        playDuration: totalPlays ? round(totalSeconds * mc / Math.max(monthlySum, totalPlays)) : 0,
        playMinutes: totalPlays ? Math.round(totalSeconds * mc / Math.max(monthlySum, totalPlays) / 60) : 0,
        playCnt: mc, playCount: mc,
        singerID: artistId(topArtist.name), singerName: topArtist.name, monthArtistName: topArtist.name,
        artistPicUrl: artistCover(topArtist.name), singerPicUrl: artistCover(topArtist.name), coverUrl: artistCover(topArtist.name),
        songName: mainSong.songName
      });
    }
    var commonMonthListen = { monthPlayInfo: monthPlayInfo, monthListenItemList: monthPlayInfo, playDurationMaxMonth: maxMonth, maxMonth: maxMonth };

    // Weather: derived from the hour of day the user listens the most
    var weather;
    if (favoriteHour >= 5 && favoriteHour < 9) {
      weather = { name: '晨光微醺', key: 'sunrise', icon: 'flash-sunrise.png', bg: 'bg-sunrise.jpg' };
    } else if (favoriteHour >= 9 && favoriteHour < 12) {
      weather = { name: '晴朗上午', key: 'base', icon: 'flash-base.png', bg: 'bg-base.jpg' };
    } else if (favoriteHour >= 12 && favoriteHour < 17) {
      weather = { name: '午后暖阳', key: 'summer', icon: 'flash-summer.png', bg: 'bg-summer.jpg' };
    } else if (favoriteHour >= 17 && favoriteHour < 20) {
      weather = { name: '落日余晖', key: 'sunset', icon: 'flash-sunset.png', bg: 'bg-sunset.jpg' };
    } else if (favoriteHour >= 20 && favoriteHour < 23) {
      weather = { name: '星夜相伴', key: 'starry', icon: 'flash-starry.png', bg: 'bg-starry.jpg' };
    } else if (favoriteHour >= 23 || (favoriteHour >= 0 && favoriteHour < 5)) {
      weather = { name: '深夜星河', key: 'starry', icon: 'flash-starry.png', bg: 'bg-starry.jpg' };
    } else {
      weather = { name: '灿烂朝阳', key: 'base', icon: 'flash-base.png', bg: 'bg-base.jpg' };
    }
    var weatherDTO = {
      weatherName: weather.name, name: weather.name, type: weather.name, weatherKey: weather.key,
      genreName: '', songName: mainSong.songName, singerName: mainSong.singerName, coverUrl: mainSong.coverUrl,
      top5Genres: [],
      weatherIcon: '/assets/report/musicWeather/themes/' + weather.icon,
      weatherBg: '/assets/report/musicWeather/themes/' + weather.bg
    };

    // Keyword page uses locally computed keywords only
    var kw = keywords.length ? String(keywords[0]) : mainSong.songName;
    var keywordDTO = {
      keyword: kw, name: kw, word: kw,
      hitNum: totalPlays, count: totalPlays, hitNumDesc: totalPlays + ' 次播放',
      topPercent: clamp(Math.round(activeDays * 100 / 365), 1, 99),
      lyric: '',
      songInfo: songDtos.slice(0, 3).map(function (s) {
        return { songName: s.songName, singerName: s.singerName, coverUrl: s.coverUrl, songID: s.songID, lyric: '', lyricLines: [] };
      }),
      keywords: keywords.slice(0, 5).map(function (k, i) { return { keyword: String(k), count: totalPlays, imageUrl: coverOf('', i) }; })
    };
    if (ai && summary) keywordDTO.lyric = caption || summary;

    // Late listening / latest song
    var latestTitle = str(payload.latestSong, mainSong.songName);
    var latestMatched = findTopSongFor(payload, latestTitle, '') || (latestTitle === mainSong.songName ? null : null);
    var latestDto = latestMatched ? songDto(latestMatched, 0) : mainSong;
    var nightShare = num(payload.nightShare, 0);
    var lateDays = nightShare > 0 ? Math.max(1, Math.round(activeDays * nightShare)) : 0;
    var latePlayDTO = {
      thisYear: {
        songName: latestTitle, singerName: latestDto.singerName, lateDays: lateDays,
        playCnt: latestDto.playCnt, coverUrl: latestDto.coverUrl, songID: latestDto.songID
      },
      lateDays: lateDays, lateTime: str(payload.latestTime, '--:--'),
      songName: latestTitle, singerName: latestDto.singerName, coverUrl: latestDto.coverUrl
    };

    // Music colours from top album covers
    var mainColor = (ai && ai.palette && str(ai.palette.accent)) ? str(ai.palette.accent) : '#ff6b3d';
    var albumColor = albumDtos.slice(0, 8).map(function (a) { return albumDto(a, a.rank - 1); });
    var musicColorDTO = {
      albumColorInfo: albumDtos.slice(0, 4), albumTop35List: albumColor, mainColor: mainColor,
      thisYear: { color: { top1Color: mainColor, albumDtoList: albumDtos.slice(0, 4), albumTop35List: albumColor } }
    };

    // Result triple: annual album/song/artist
    var annualAlbum = albumDtos[0] || albumDto({ album: payload.topAlbum || mainSong.albumName, artist: mainSong.singerName, artworkUrl: mainSong.coverUrl, plays: mainSong.playCnt, hours: totalHours }, 0);
    var annualSong = songDtos[0] || mainSong;

    // New discoveries
    var newDiscoveryDTO = {
      totalArtistCount: uniqueArtists, artistCount: uniqueArtists, newArtistCount: uniqueArtists,
      newArtistList: artistDtos.slice(0, 6), artistList: artistDtos,
      totalSongCount: uniqueSongs, newSongCount: uniqueSongs
    };

    var musicMentorDTO = {
      currentPlay: annualSong, niche: annualSong, newSong: annualSong,
      playNewSongNum: uniqueSongs, songCount: uniqueSongs, nichePlayUnt: uniqueSongs,
      songName: annualSong.songName, singerName: annualSong.singerName, coverUrl: annualSong.coverUrl,
      playCnt: annualSong.playCnt
    };

    var loopSongDTO = songDto(topSong || { title: payload.loopSong, artist: payload.loopArtist, plays: payload.loopCount }, 0);
    loopSongDTO.playCnt = num(payload.loopCount, loopSongDTO.playCnt);
    loopSongDTO.playCount = loopSongDTO.playCnt;
    loopSongDTO.playNum = loopSongDTO.playCnt;

    var firstDate = payload.firstPlay && payload.firstPlay.date ? String(payload.firstPlay.date).replace(/\./g, '-') : '';
    var regTime = 0;
    if (firstDate) {
      var parts = firstDate.split('-');
      if (parts.length === 2) {
        var dt = new Date(year, Number(parts[0]) - 1, Number(parts[1]));
        regTime = dt.getTime();
      }
    }

    var meetTimeOverview = {
      playCount: totalPlays, playNum: totalPlays, playTime: totalSeconds, playDuration: totalSeconds,
      regTime: regTime || new Date(year, 0, 1).getTime(), regDate: regTime || new Date(year, 0, 1).getTime(),
      listenDays: activeDays
    };

    var resultTheme = { name: (payload.peakHour >= 18 || payload.peakHour < 6) ? 'star' : 'amber' };

    var report = {
      userId: 10000001,
      year: year,
      meetTimeOverview: meetTimeOverview,
      newDiscoveryDTO: newDiscoveryDTO,
      musicMentorDTO: musicMentorDTO,
      continuousDTO: continuousDTO,
      seasonsListen: seasonsListen,
      seasonSummary: { ratio: seasonRatio },
      musicWeather: weatherDTO,
      loopSongDTO: loopSongDTO,
      latePlayDTO: latePlayDTO,
      commonMonthListen: commonMonthListen,
      listenTimePeriod: listenTimePeriod,
      keyWord: keywordDTO,
      musicColor: musicColorDTO,
      annualPlaylistAlbumList: albumDtos,
      annualSongList: songDtos,
      annualSingerList: artistDtos,
      annualPlaylist: { items: songDtos },
      annualPlaylistState: { created: false },
      fourChaptersOfLife: { chapters: [], title: '人生四季', summary: '四季如歌' },
      resultTheme: resultTheme
    };

    return report;
  }

  window.PixelPlayerAnnualAdapter = { build: build };
})();
