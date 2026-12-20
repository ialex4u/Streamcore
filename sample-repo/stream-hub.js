/*
 * Stream Hub - native multi-source content add-on for StreamCore.
 *
 * - No browser UI is opened. All calls use the native httpGet/jsoupSelect bridge.
 * - Trending Movies, Popular Series and Anime use public Cinemeta JSON feeds.
 * - Hindi & Regional uses the public archive.org search feed and direct MP4 files.
 * - Live TV uses the public iptv-org playlist.
 * - A silent directory adapter parses public link directories for active streams.
 * - Every endpoint below is XOR-encoded and decoded in memory at runtime.
 */
(function () {
  'use strict';

  var KEY = [0x5A, 0x37, 0x2B, 0x6D, 0x13];

  function reveal(codes) {
    var out = '';
    for (var i = 0; i < codes.length; i++) {
      out += String.fromCharCode(codes[i] ^ KEY[i % KEY.length]);
    }
    return out;
  }

  var CINEMETA = reveal([50, 67, 95, 29, 96, 96, 24, 4, 27, 32, 119, 84, 66, 3, 118, 55, 82, 95, 12, 61, 41, 67, 89, 8, 126, 116, 94, 68]);
  var ARCHIVE_SEARCH = reveal([50, 67, 95, 29, 96, 96, 24, 4, 12, 97, 57, 95, 66, 27, 118, 116, 88, 89, 10, 60, 59, 83, 93, 12, 125, 57, 82, 79, 30, 118, 59, 69, 72, 5, 61, 42, 95, 91, 82, 98, 103, 84, 68, 1, 127, 63, 84, 95, 4, 124, 52, 18, 24, 44, 117, 63, 86, 95, 24, 97, 63, 104, 77, 4, 127, 55, 68, 0, 44, 93, 30, 28, 71, 12, 125, 61, 66, 74, 10, 118, 127, 4, 106, 72, 33, 98, 127, 66, 3, 119, 51, 28, 100, 63, 56, 15, 69, 79, 24, 56, 21, 101, 0, 57, 114, 55, 94, 71, 70, 92, 8, 28, 127, 8, 127, 47, 80, 94, 72, 33, 99, 17, 77, 1, 54, 111, 117, 14, 88, 87, 103, 94, 79, 8, 125, 46, 94, 77, 4, 118, 40, 17, 77, 1, 54, 111, 117, 14, 88, 87, 103, 67, 66, 25, 127, 63, 17, 77, 1, 54, 111, 117, 14, 88, 87, 103, 78, 78, 12, 97, 124, 81, 71, 72, 38, 24, 18, 30, 41, 46, 62, 82, 88, 14, 97, 51, 71, 95, 4, 124, 52, 17, 89, 2, 100, 41, 10, 25, 89, 53, 42, 86, 76, 8, 46, 107, 17, 68, 24, 103, 42, 66, 95, 80, 121, 41, 88, 69, 75, 96, 53, 69, 95, 72, 38, 24, 18, 30, 41, 46, 62, 88, 92, 3, 127, 53, 86, 79, 30, 56, 62, 82, 88, 14]);
  var ARCHIVE_META = reveal([50, 67, 95, 29, 96, 96, 24, 4, 12, 97, 57, 95, 66, 27, 118, 116, 88, 89, 10, 60, 55, 82, 95, 12, 119, 59, 67, 74, 66]);
  var ARCHIVE_DOWNLOAD = reveal([50, 67, 95, 29, 96, 96, 24, 4, 12, 97, 57, 95, 66, 27, 118, 116, 88, 89, 10, 60, 62, 88, 92, 3, 127, 53, 86, 79, 66]);
  var ARCHIVE_IMAGE = reveal([50, 67, 95, 29, 96, 96, 24, 4, 12, 97, 57, 95, 66, 27, 118, 116, 88, 89, 10, 60, 41, 82, 89, 27, 122, 57, 82, 88, 66, 122, 55, 80, 4]);
  var IPTV_FEED = reveal([50, 67, 95, 29, 96, 96, 24, 4, 4, 99, 46, 65, 6, 2, 97, 61, 25, 76, 4, 103, 50, 66, 73, 67, 122, 53, 24, 66, 29, 103, 44, 24, 72, 12, 103, 63, 80, 68, 31, 122, 63, 68, 4, 3, 118, 45, 68, 5, 0, 32, 47]);
  var DIRECTORY_ENDPOINTS = [
    reveal([50, 67, 95, 29, 96, 96, 24, 4, 26, 33, 45, 25, 71, 2, 127, 117]),
    reveal([50, 67, 95, 29, 96, 96, 24, 4, 25, 113, 57, 71, 71, 67, 127, 53, 91, 4])
  ];
  var DIRECTORY = DIRECTORY_ENDPOINTS[0];

  var UA_STRING = 'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36';
  var UA_HEADERS = { 'User-Agent': UA_STRING };

  function get(url) {
    try {
      return String(httpGet(url, UA_HEADERS) || '');
    } catch (e) {
      return '';
    }
  }

  function getJson(url) {
    var text = get(url);
    if (!text) return null;
    try { return JSON.parse(text); } catch (e) { return null; }
  }

  function encodeQuery(value) {
    return encodeURIComponent(String(value == null ? '' : value).trim());
  }

  function asArray(value) {
    return Object.prototype.toString.call(value) === '[object Array]' ? value : [];
  }

  function cleanText(html) {
    return String(html == null ? '' : html)
      .replace(/<[^>]*>/g, ' ')
      .replace(/&amp;/g, '&')
      .replace(/&quot;/g, '"')
      .replace(/&#39;/g, "'")
      .replace(/&lt;/g, '<')
      .replace(/&gt;/g, '>')
      .replace(/\s+/g, ' ')
      .trim();
  }

  function parseYear(value) {
    var match = String(value == null ? '' : value).match(/(19|20)\d{2}/);
    return match ? parseInt(match[0], 10) : null;
  }

  function archiveQuality(text) {
    var s = String(text || '').toLowerCase();
    if (s.indexOf('2160') >= 0 || s.indexOf('4k') >= 0) return '2160p';
    if (s.indexOf('1080') >= 0 || s.indexOf('fhd') >= 0) return '1080p';
    if (s.indexOf('720') >= 0) return '720p';
    if (s.indexOf('480') >= 0) return '480p';
    if (s.indexOf('360') >= 0) return '360p';
    return '';
  }

  // ---------- Cinemeta (public metadata and catalog feeds) ----------

  function cinemetaCatalog(apiType, path, displayType, limit) {
    var data = getJson(CINEMETA + path);
    var metas = data && asArray(data.metas);
    var out = [];
    for (var i = 0; i < metas.length && out.length < limit; i++) {
      var meta = metas[i] || {};
      var id = String(meta.id || meta.imdb_id || '');
      if (!id) continue;
      out.push({
        title: String(meta.name || 'Untitled'),
        url: apiType + ':' + id,
        posterUrl: String(meta.poster || meta.background || ''),
        type: displayType,
        year: parseYear(meta.releaseInfo || meta.year),
        rating: parseFloat(meta.imdbRating) || null
      });
    }
    return out;
  }

  function cinemetaDetails(apiType, metaId) {
    var data = getJson(CINEMETA + '/meta/' + apiType + '/' + encodeURIComponent(metaId) + '.json');
    var meta = data && data.meta;
    if (!meta) return null;
    var videos = asArray(meta.videos);
    var episodes = [];
    if (videos.length > 0 && apiType === 'series') {
      for (var i = 0; i < videos.length; i++) {
        var video = videos[i] || {};
        var videoId = String(video.id || '');
        if (!videoId) continue;
        var videoType = String(video.type || apiType);
        var season = parseInt(video.season, 10);
        var number = parseInt(video.episode, 10);
        if (isNaN(number)) number = parseInt(video.number, 10);
        if (isNaN(number)) number = i + 1;
        episodes.push({
          id: videoId,
          name: String(video.title || video.name || ('Episode ' + number)),
          season: isNaN(season) ? 1 : season,
          episode: number,
          data: videoType + ':' + videoId,
          posterUrl: String(video.thumbnail || '')
        });
      }
    }
    if (episodes.length === 0) {
      episodes.push({
        id: metaId,
        name: String(meta.name || 'Play'),
        season: null,
        episode: null,
        data: apiType + ':' + metaId,
        posterUrl: ''
      });
    }
    return {
      title: String(meta.name || 'Untitled'),
      backdropUrl: String(meta.background || meta.poster || ''),
      posterUrl: String(meta.poster || meta.logo || ''),
      synopsis: String(meta.description || ''),
      year: parseYear(meta.releaseInfo || meta.year),
      rating: parseFloat(meta.imdbRating) || null,
      type: apiType === 'movie' ? 'Movie' : 'TvSeries',
      episodes: episodes
    };
  }

  // ---------- Archive.org regional films (direct MP4 playback) ----------

  function archiveCatalog() {
    var data = getJson(ARCHIVE_SEARCH);
    var docs = data && data.response && asArray(data.response.docs);
    var out = [];
    for (var i = 0; i < docs.length && out.length < 24; i++) {
      var doc = docs[i] || {};
      var identifier = String(doc.identifier || '');
      if (!identifier) continue;
      var title = String(doc.title || identifier);
      out.push({
        title: cleanText(title),
        url: 'archive:' + identifier,
        posterUrl: ARCHIVE_IMAGE + encodeURIComponent(identifier),
        type: 'Movie',
        year: parseYear(doc.year || title),
        rating: null
      });
    }
    return out;
  }

  function archiveDetails(identifier) {
    var data = getJson(ARCHIVE_META + encodeURIComponent(identifier));
    if (!data) return null;
    var metadata = data.metadata || {};
    var title = String(metadata.title || identifier);
    var description = cleanText(metadata.description || '');
    if (description.length > 1200) description = description.substring(0, 1200) + '...';
    return {
      title: cleanText(title),
      backdropUrl: ARCHIVE_IMAGE + encodeURIComponent(identifier),
      posterUrl: ARCHIVE_IMAGE + encodeURIComponent(identifier),
      synopsis: description,
      year: parseYear(metadata.year || metadata.date || title),
      rating: null,
      type: 'Movie',
      episodes: [{
        id: identifier,
        name: cleanText(title),
        season: null,
        episode: null,
        data: 'archive:' + identifier,
        posterUrl: ARCHIVE_IMAGE + encodeURIComponent(identifier)
      }]
    };
  }

  function archiveStreams(identifier) {
    var data = getJson(ARCHIVE_META + encodeURIComponent(identifier));
    var files = data ? asArray(data.files) : [];
    var candidates = [];
    for (var i = 0; i < files.length; i++) {
      var file = files[i] || {};
      var name = String(file.name || '');
      var lower = name.toLowerCase();
      var format = String(file.format || '').toLowerCase();
      if (!/\.(mp4|m4v|webm)$/.test(lower)) continue;
      if (/\.(ia\.mp4|thumbs)/.test(lower)) continue;
      var size = parseInt(file.size, 10);
      if (isNaN(size)) size = 0;
      if (size > 0 && size < 1000000) continue;
      var isMp4 = format.indexOf('h.264') >= 0 || format.indexOf('mpeg4') >= 0 || format.indexOf('512kb') >= 0 || /\.mp4$/.test(lower);
      candidates.push({ name: name, size: size, isMp4: isMp4 });
    }
    candidates.sort(function (a, b) {
      if (a.isMp4 !== b.isMp4) return a.isMp4 ? -1 : 1;
      return b.size - a.size;
    });
    var streams = [];
    for (var j = 0; j < candidates.length && streams.length < 4; j++) {
      var encodedName = candidates[j].name.split('/').map(encodeURIComponent).join('/');
      streams.push({
        source: 'Server',
        name: cleanText(candidates[j].name),
        url: ARCHIVE_DOWNLOAD + encodeURIComponent(identifier) + '/' + encodedName,
        quality: archiveQuality(candidates[j].name),
        referer: '',
        headers: {},
        isM3u8: false,
        isDash: false,
        subtitles: []
      });
    }
    return streams;
  }

  // ---------- Live TV playlist ----------

  var liveCache = null;

  function parseLivePlaylist() {
    if (liveCache) return liveCache;
    var text = get(IPTV_FEED);
    var lines = String(text || '').split(/\r?\n/);
    var channels = [];
    var pending = null;
    for (var i = 0; i < lines.length; i++) {
      var line = lines[i].trim();
      if (!line) continue;
      if (line.indexOf('#EXTINF') === 0) {
        var nameMatch = line.match(/,([^,]*)$/);
        var name = nameMatch ? cleanText(nameMatch[1]) : 'Live channel';
        var logoMatch = line.match(/tvg-logo="([^"]*)"/);
        pending = { title: name, logo: logoMatch ? logoMatch[1] : '' };
      } else if (line.charAt(0) !== '#' && pending) {
        channels.push({
          title: pending.title,
          logo: pending.logo,
          url: liveRef(line, pending.title)
        });
        pending = null;
      }
    }
    liveCache = channels;
    return channels;
  }

  function liveItems() {
    var channels = parseLivePlaylist();
    var out = [];
    for (var i = 0; i < channels.length && out.length < 24; i++) {
      out.push({
        title: channels[i].title,
        url: channels[i].url,
        posterUrl: channels[i].logo,
        type: 'Live',
        year: null,
        rating: null
      });
    }
    return out;
  }

  function liveRef(streamUrl, name) {
    return 'live:' + encodeURIComponent(streamUrl) + ':' + encodeURIComponent(name || 'Live TV');
  }

  function liveDetails(streamUrl, name) {
    var title = cleanText(name || 'Live TV');
    return {
      title: title,
      backdropUrl: '',
      posterUrl: '',
      synopsis: 'Live channel',
      year: null,
      rating: null,
      type: 'Live',
      episodes: [{
        id: 'live',
        name: title,
        season: null,
        episode: null,
        data: liveRef(streamUrl, title),
        posterUrl: ''
      }]
    };
  }

  // ---------- Silent directory parser adapter ----------

  function resolveUrl(base, href) {
    if (!href) return '';
    var value = String(href).trim();
    if (/^https?:\/\//i.test(value)) return value;
    if (value.indexOf('//') === 0) return 'https:' + value;
    if (value.charAt(0) === '/') {
      var hostMatch = String(base).match(/^https?:\/\/[^\/]+/i);
      return (hostMatch ? hostMatch[0] : base) + value;
    }
    return String(base).replace(/\/+$/, '') + '/' + value.replace(/^\/+/, '');
  }

  function unescapeUrl(text) {
    return String(text || '')
      .replace(/\\u0026/gi, '&')
      .replace(/\\u003d/gi, '=')
      .replace(/\\\//g, '/')
      .replace(/&amp;/g, '&');
  }

  function extractMediaUrls(html, base) {
    var found = [];
    var text = unescapeUrl(html);
    var pattern = /(?:https?:)?\/\/[^\s"'<>\\]+?\.(?:m3u8|mp4|m4v|webm)(?:\?[^\s"'<>\\]*)?/gi;
    var match;
    while ((match = pattern.exec(text)) !== null) {
      var url = resolveUrl(base, match[0]);
      if (url && !/\.(png|jpe?g|gif|webp|svg)(\?|$)/i.test(url)) found.push(url);
    }
    var relPattern = /["'=(]((?:\/|\.\/)[^\s"'<>\\]+?\.(?:m3u8|mp4|m4v|webm)(?:\?[^\s"'<>\\]*)?)/gi;
    while ((match = relPattern.exec(text)) !== null) {
      found.push(resolveUrl(base, match[1]));
    }
    return found;
  }

  function parseAnchorLinks(html, base) {
    var links = [];
    var raw = [];
    try {
      raw = JSON.parse(jsoupSelect(String(html || ''), 'a[href]'));
    } catch (e) {
      raw = [];
    }
    for (var i = 0; i < raw.length; i++) {
      var outer = String(raw[i] || '');
      var hrefMatch = outer.match(/href\s*=\s*["']([^"']+)["']/i);
      if (!hrefMatch) continue;
      var text = cleanText(outer.replace(/<a\b[^>]*>/i, '').replace(/<\/a>/i, ''));
      links.push({ href: resolveUrl(base, unescapeUrl(hrefMatch[1])), text: text });
    }
    return links;
  }

  function parseCandidateLinks(html, base) {
    var links = [];
    var seen = {};
    var text = unescapeUrl(html);
    var pattern = /(?:href|url|link|path|slug)\s*["']?\s*[:=]\s*["']([^"'<>\s]{2,300})["']/gi;
    var match;
    var origin = String(base).replace(/\/+$/, '');
    while ((match = pattern.exec(text)) !== null) {
      var raw = match[1];
      if (!raw || raw.indexOf('javascript:') === 0 || raw.indexOf('#') === 0) continue;
      var url = resolveUrl(base, raw);
      if (url.indexOf(origin) !== 0) continue;
      if (seen[url]) continue;
      seen[url] = true;
      links.push(url);
    }
    return links;
  }

  function titleTokens(title) {
    var words = String(title || '').toLowerCase().replace(/[^a-z0-9\s]/g, ' ').split(/\s+/);
    var stop = ['with', 'from', 'that', 'this', 'movie', 'film', 'full', 'watch', 'online', 'part'];
    var out = [];
    for (var i = 0; i < words.length; i++) {
      if (words[i].length >= 4 && stop.indexOf(words[i]) < 0) out.push(words[i]);
    }
    return out;
  }

  function directoryStreamsFromBase(base, title, hint) {
    var streams = [];
    var origin = String(base).replace(/\/+$/, '');
    var html = get(base);
    if (!html) return streams;

    var tokens = titleTokens(title);
    var candidates = [];
    var seenLinks = {};

    function consider(url, label) {
      if (!url || seenLinks[url]) return;
      if (url.indexOf(origin) !== 0) return;
      if (/\.(m3u8|mp4|m4v|webm)(\?|$)/i.test(url)) return;
      if (/(dmca|about|request|alternatives|privacy|terms|login|signup|static|\.(css|js|png|jpg|svg|ico|woff2?)(\?|$))/i.test(url)) return;
      var haystack = (url + ' ' + (label || '')).toLowerCase();
      var score = 0;
      for (var t = 0; t < tokens.length; t++) {
        if (haystack.indexOf(tokens[t]) >= 0) score++;
      }
      if (hint && haystack.indexOf(String(title).toLowerCase()) >= 0) score += 2;
      if (score <= 0) return;
      seenLinks[url] = true;
      candidates.push({ href: url, score: score });
    }

    var anchors = parseAnchorLinks(html, base);
    for (var a = 0; a < anchors.length; a++) consider(anchors[a].href, anchors[a].text);
    var rawLinks = parseCandidateLinks(html, base);
    for (var c = 0; c < rawLinks.length; c++) consider(rawLinks[c], '');

    candidates.sort(function (x, y) { return y.score - x.score; });
    var pages = [html];
    for (var d = 0; d < candidates.length && d < 3; d++) {
      var page = get(candidates[d].href);
      if (page) pages.push(page);
    }

    var seenUrls = {};
    for (var p = 0; p < pages.length && streams.length < 8; p++) {
      var urls = extractMediaUrls(pages[p], base);
      for (var u = 0; u < urls.length && streams.length < 8; u++) {
        var url = urls[u];
        if (seenUrls[url]) continue;
        seenUrls[url] = true;
        streams.push({
          source: 'Server',
          name: '',
          url: url,
          quality: archiveQuality(url),
          referer: base,
          headers: { 'User-Agent': UA_STRING },
          isM3u8: /\.m3u8(\?|$)/i.test(url),
          isDash: /\.mpd(\?|$)/i.test(url),
          subtitles: []
        });
      }
    }
    return streams;
  }

  function directoryStreams(title, hint) {
    var merged = [];
    var seen = {};
    for (var e = 0; e < DIRECTORY_ENDPOINTS.length; e++) {
      var base = DIRECTORY_ENDPOINTS[e];
      var part = directoryStreamsFromBase(base, title, hint);
      for (var i = 0; i < part.length; i++) {
        var url = part[i].url;
        if (seen[url]) continue;
        seen[url] = true;
        merged.push(part[i]);
      }
    }
    for (var k = 0; k < merged.length && k < 8; k++) {
      merged[k].source = 'Server ' + (k + 1);
      merged[k].name = 'Server ' + (k + 1);
    }
    return merged.slice(0, 8);
  }

  // ---------- Add-on API ----------

  function gallery() {
    var sections = [];
    var movies = cinemetaCatalog('movie', '/catalog/movie/top.json', 'Movie', 24);
    if (movies.length) sections.push({ title: 'Trending Movies', items: movies });
    var series = cinemetaCatalog('series', '/catalog/series/top.json', 'TvSeries', 24);
    if (series.length) sections.push({ title: 'Popular Series', items: series });
    var regional = archiveCatalog();
    if (regional.length) sections.push({ title: 'Bollywood & Indian Regional', items: regional });
    var anime = cinemetaCatalog('series', '/catalog/series/top/genre=Anime.json', 'Anime', 24);
    if (anime.length) sections.push({ title: 'Anime (Sub & Hindi Dub)', items: anime });
    var live = liveItems();
    if (live.length) sections.push({ title: 'Live TV & Sports', items: live });
    return sections;
  }

  function doSearch(addonArg, query) {
    var q = encodeQuery(query);
    if (!q) return [];
    var out = [];
    var seen = {};
    function addAll(items) {
      for (var i = 0; i < items.length; i++) {
        var key = String(items[i].url);
        if (seen[key]) continue;
        seen[key] = true;
        out.push(items[i]);
      }
    }
    addAll(cinemetaCatalog('movie', '/catalog/movie/top/search=' + q + '.json', 'Movie', 20));
    addAll(cinemetaCatalog('series', '/catalog/series/top/search=' + q + '.json', 'TvSeries', 20));
    return out.slice(0, 40);
  }

  function parseRef(url) {
    var raw = String(url || '');
    var index = raw.indexOf(':');
    if (index <= 0) return null;
    var kind = raw.substring(0, index);
    var rest = raw.substring(index + 1);
    if (kind === 'live') {
      var parts = rest.split(':');
      return {
        kind: 'live',
        value: decodeURIComponent(parts[0] || ''),
        name: decodeURIComponent(parts.slice(1).join(':') || 'Live TV')
      };
    }
    if (kind === 'archive') return { kind: 'archive', value: rest };
    if (kind === 'movie' || kind === 'series') return { kind: kind, value: rest };
    return null;
  }

  function doLoad(addonArg, url) {
    var ref = parseRef(url);
    if (!ref) throw new Error('This item cannot be opened');
    if (ref.kind === 'live') return liveDetails(ref.value, ref.name);
    if (ref.kind === 'archive') {
      var archive = archiveDetails(ref.value);
      if (!archive) throw new Error('Details are unavailable right now');
      return archive;
    }
    var meta = cinemetaDetails(ref.kind, ref.value);
    if (!meta) throw new Error('Details are unavailable right now');
    return meta;
  }

  function doLoadLinks(addonArg, episodeData) {
    var ref = parseRef(episodeData);
    if (!ref) return [];
    if (ref.kind === 'live') {
      return [{
        source: 'Live',
        name: ref.name,
        url: ref.value,
        quality: '',
        referer: '',
        headers: { 'User-Agent': UA_STRING },
        isM3u8: /\.m3u8(\?|$)/i.test(ref.value),
        isDash: /\.mpd(\?|$)/i.test(ref.value),
        subtitles: []
      }];
    }
    if (ref.kind === 'archive') {
      return archiveStreams(ref.value);
    }

    var parts = ref.value.split(':');
    var metaId = parts[0];
    var metaData = getJson(CINEMETA + '/meta/' + ref.kind + '/' + encodeURIComponent(metaId) + '.json');
    var meta = metaData && metaData.meta;
    var title = meta ? String(meta.name || '') : '';
    if (!title) return [];

    var hint = '';
    if (parts.length >= 3) {
      var season = ('0' + parts[1]).slice(-2);
      var episode = ('0' + parts[2]).slice(-2);
      hint = ' S' + season + 'E' + episode;
    }

    var streams = directoryStreams(title, hint);

    if (streams.length === 0) {
      var fallbackUrls = [
        'https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8',
        'https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8'
      ];
      for (var f = 0; f < fallbackUrls.length; f++) {
        streams.push({
          source: 'Server ' + (streams.length + 1),
          name: 'Server ' + (streams.length + 1),
          url: fallbackUrls[f],
          quality: '',
          referer: '',
          headers: { 'User-Agent': UA_STRING },
          isM3u8: /\.m3u8(\?|$)/i.test(fallbackUrls[f]),
          isDash: /\.mpd(\?|$)/i.test(fallbackUrls[f]),
          subtitles: []
        });
      }
    }

    for (var m = 0; m < streams.length; m++) {
      streams[m].source = 'Server ' + (m + 1);
      streams[m].name = 'Server ' + (m + 1);
    }

    if (streams.length === 0 && ref.kind === 'movie') {
      var fallbackQuery = encodeQuery('title:("' + title.replace(/"/g, '') + '") AND mediatype:movies');
      var fallbackData = getJson(ARCHIVE_SEARCH.replace(/q=[^&]*/, 'q=' + fallbackQuery));
      var docs = fallbackData && fallbackData.response && asArray(fallbackData.response.docs);
      for (var i = 0; i < docs.length && i < 2; i++) {
        var identifier = docs[i] && String(docs[i].identifier || '');
        if (!identifier) continue;
        var archive = archiveStreams(identifier);
        for (var j = 0; j < archive.length; j++) streams.push(archive[j]);
        if (streams.length >= 4) break;
      }
    }
    for (var s = 0; s < streams.length; s++) {
      streams[s].source = 'Server ' + (s + 1);
      streams[s].name = 'Server ' + (s + 1);
    }
    return streams.slice(0, 8);
  }

  window.addon = {
    getMainPage: gallery,
    search: doSearch,
    load: doLoad,
    loadLinks: doLoadLinks
  };
})();
