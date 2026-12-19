/*
 * StreamCore sample add-on: Internet Archive public-domain media.
 *
 * Contract:
 *   getMainPage(addon) -> [{ title, items: [MediaItem] }]
 *   search(addon, query) -> [MediaItem]
 *   load(addon, url) -> MediaDetails
 *   loadLinks(addon, episodeData) -> [StreamLink]
 *
 * Uses the global httpGet(url, headers) helper from the StreamCore add-on runtime.
 * No API key is needed. All content comes from archive.org public-domain collections.
 */

const ARCHIVE_SEARCH_URL = 'https://archive.org/advancedsearch.php';
const ARCHIVE_METADATA_URL = 'https://archive.org/metadata/';
const ARCHIVE_DOWNLOAD_URL = 'https://archive.org/download/';
const ARCHIVE_DETAILS_URL = 'https://archive.org/details/';
const ARCHIVE_IMAGE_URL = 'https://archive.org/services/img/';
const ARCHIVE_MP4_FILTER = ' AND (format:(h.264) OR format:(MPEG4))';

function archiveRequestJson(url) {
  const body = httpGet(url, { Accept: 'application/json' });
  return JSON.parse(body);
}

function archiveCleanText(value, fallback) {
  if (value === undefined || value === null) return fallback || '';
  let text;
  if (Array.isArray(value)) {
    text = value.join(' ');
  } else {
    text = String(value);
  }
  text = text
    .replace(/<br\s*\/?>/gi, ' ')
    .replace(/<[^>]*>/g, ' ')
    .replace(/&nbsp;/gi, ' ')
    .replace(/&amp;/gi, '&')
    .replace(/&quot;/gi, '"')
    .replace(/&#39;/gi, "'")
    .replace(/\s+/g, ' ')
    .trim();
  return text || (fallback || '');
}

function archiveFirstValue(value) {
  if (Array.isArray(value)) return value.length > 0 ? value[0] : '';
  if (value === undefined || value === null) return '';
  return value;
}

function archiveYearFrom(metadata) {
  const candidates = [metadata.year, metadata.date, metadata.publicdate];
  for (let i = 0; i < candidates.length; i++) {
    const raw = String(archiveFirstValue(candidates[i] || '')).trim();
    const match = raw.match(/(\d{4})/);
    if (match) {
      const year = parseInt(match[1], 10);
      if (year >= 1850 && year <= 2100) return year;
    }
  }
  return null;
}

function archiveField(name) {
  return 'fl%5B%5D=' + encodeURIComponent(name);
}

function archiveSearchUrl(query, rows, sort) {
  const parts = [
    'q=' + encodeURIComponent(query),
    archiveField('identifier'),
    archiveField('title'),
    archiveField('year'),
    archiveField('description'),
    'rows=' + rows,
    'page=1',
    'output=json',
  ];
  if (sort) {
    parts.push('sort%5B%5D=' + encodeURIComponent(sort));
  }
  return ARCHIVE_SEARCH_URL + '?' + parts.join('&');
}

function archiveToMediaItem(doc) {
  if (!doc || !doc.identifier) return null;
  const identifier = String(doc.identifier);
  const rawTitle = archiveFirstValue(doc.title);
  const title = archiveCleanText(rawTitle, identifier);
  const year = archiveYearFrom({ year: doc.year });
  return {
    title: title,
    url: ARCHIVE_DETAILS_URL + identifier,
    posterUrl: ARCHIVE_IMAGE_URL + identifier,
    type: 'Movie',
    year: year,
    rating: null,
    addonId: '',
  };
}

function archiveSearchDocs(query, rows, sort) {
  const json = archiveRequestJson(archiveSearchUrl(query, rows, sort));
  const response = json && json.response ? json.response : {};
  const docs = Array.isArray(response.docs) ? response.docs : [];
  const items = [];
  for (let i = 0; i < docs.length; i++) {
    const item = archiveToMediaItem(docs[i]);
    if (item) items.push(item);
  }
  return items;
}

function archiveIsVideoFile(file) {
  if (!file || !file.name) return false;
  if (String(file['private'] || '').toLowerCase() === 'true') return false;
  const name = String(file.name);
  if (name.indexOf('.thumbs/') === 0) return false;
  if (!/\.mp4$/i.test(name)) return false;
  return true;
}

function archiveVideoFiles(files) {
  const result = [];
  for (let i = 0; i < files.length; i++) {
    if (archiveIsVideoFile(files[i])) result.push(files[i]);
  }
  return result;
}

function archiveBaseKey(name) {
  let base = String(name).split('/').pop().replace(/\.[A-Za-z0-9]+$/, '');
  base = base.toLowerCase();
  base = base.replace(
    /[_\-\s.]*(2160p|1440p|1080p|720p|480p|360p|240p|4k|fullhd|fulldvd|hd|sd|512kb|256kb|128kb|64kb|mpeg4|h\.?264|x264|derivative|ia)\b/g,
    ''
  );
  base = base.replace(/[_\-\s.]+/g, ' ').trim();
  return base || String(name).toLowerCase();
}

function archiveGroupFiles(videos) {
  const order = [];
  const groups = {};
  for (let i = 0; i < videos.length; i++) {
    const key = archiveBaseKey(videos[i].name);
    if (!groups[key]) {
      groups[key] = [];
      order.push(key);
    }
    groups[key].push(videos[i]);
  }
  const result = [];
  for (let i = 0; i < order.length; i++) {
    result.push(groups[order[i]]);
  }
  return result;
}

function archiveHeightOf(file) {
  const height = parseInt(String(file.height || ''), 10);
  if (!isNaN(height) && height > 0) return height;
  const width = parseInt(String(file.width || ''), 10);
  if (!isNaN(width) && width > 0) return Math.round((width * 9) / 16);
  const name = String(file.name || '').toLowerCase();
  const match = name.match(/(2160|1440|1080|720|480|360|240)p/);
  if (match) return parseInt(match[1], 10);
  if (name.indexOf('4k') >= 0) return 2160;
  return 0;
}

function archiveSizeOf(file) {
  const size = parseInt(String(file.size || ''), 10);
  return isNaN(size) || size < 0 ? 0 : size;
}

function archiveQualityLabel(file) {
  const height = archiveHeightOf(file);
  if (height >= 2160) return '2160p';
  if (height >= 1440) return '1440p';
  if (height >= 1080) return '1080p';
  if (height >= 720) return '720p';
  if (height >= 480) return '480p';
  if (height >= 360) return '360p';
  const size = archiveSizeOf(file);
  if (size >= 200 * 1024 * 1024) return 'HD';
  if (size > 0) return 'SD';
  return 'MP4';
}

function archiveTitleFromFile(name) {
  let base = String(name).split('/').pop().replace(/\.[A-Za-z0-9]+$/, '');
  base = base.replace(/[_]+/g, ' ').replace(/\s+/g, ' ').trim();
  return base || 'Untitled';
}

function archiveEncodePath(path) {
  return String(path)
    .split('/')
    .map(function (part) {
      return encodeURIComponent(part);
    })
    .join('/');
}

function archiveIdentifierFrom(value) {
  let text = String(value === undefined || value === null ? '' : value).trim();
  if (!text) return '';
  const detailsIndex = text.indexOf('/details/');
  if (detailsIndex >= 0) {
    text = text.substring(detailsIndex + '/details/'.length);
  }
  text = text.split('?')[0].split('#')[0];
  text = text.split('/')[0];
  try {
    text = decodeURIComponent(text);
  } catch (error) {
    // Keep the raw value when it is not valid percent-encoding.
  }
  return text.trim();
}

function archiveMetadata(identifier) {
  const data = archiveRequestJson(ARCHIVE_METADATA_URL + encodeURIComponent(identifier));
  if (!data || typeof data !== 'object') {
    throw new Error('Internet Archive returned an empty metadata response.');
  }
  return data;
}

function archiveBestGroup(groups) {
  let best = groups[0];
  let bestScore = -1;
  for (let i = 0; i < groups.length; i++) {
    const group = groups[i];
    let score = 0;
    for (let j = 0; j < group.length; j++) {
      score += archiveSizeOf(group[j]);
    }
    if (score > bestScore) {
      bestScore = score;
      best = group;
    }
  }
  return best;
}

function getMainPage(addon) {
  const sections = [
    {
      title: 'Classic Feature Films',
      query: 'collection:(feature_films) AND mediatype:(movies)' + ARCHIVE_MP4_FILTER,
      sort: 'downloads desc',
      rows: 12,
    },
    {
      title: 'Classic Cartoons',
      query: 'collection:(classic_cartoons) AND mediatype:(movies)' + ARCHIVE_MP4_FILTER,
      sort: 'downloads desc',
      rows: 12,
    },
    {
      title: 'Sci-Fi & Horror Classics',
      query: 'collection:(SciFi_Horror) AND mediatype:(movies)' + ARCHIVE_MP4_FILTER,
      sort: 'downloads desc',
      rows: 12,
    },
    {
      title: 'Silent Film Classics',
      query: 'collection:(silent_films) AND mediatype:(movies)' + ARCHIVE_MP4_FILTER,
      sort: 'downloads desc',
      rows: 12,
    },
  ];

  const result = [];
  let lastError = null;
  for (let i = 0; i < sections.length; i++) {
    const section = sections[i];
    try {
      const items = archiveSearchDocs(section.query, section.rows, section.sort);
      if (items.length > 0) {
        result.push({ title: section.title, items: items });
      }
    } catch (error) {
      lastError = error;
    }
  }
  if (result.length === 0) {
    const detail = lastError && lastError.message ? lastError.message : 'unknown error';
    throw new Error('Internet Archive did not return any home sections: ' + detail);
  }
  return result;
}

function search(addon, query) {
  const term = String(query === undefined || query === null ? '' : query)
    .replace(/[\\"]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
  if (!term) return [];

  const quoted =
    'mediatype:(movies) AND (title:("' + term + '") OR description:("' + term + '"))' + ARCHIVE_MP4_FILTER;
  let items = archiveSearchDocs(quoted, 30, 'downloads desc');
  if (items.length === 0) {
    const plain =
      'mediatype:(movies) AND (title:(' + term + ') OR description:(' + term + '))' + ARCHIVE_MP4_FILTER;
    items = archiveSearchDocs(plain, 30, 'downloads desc');
  }
  return items;
}

function load(addon, url) {
  const identifier = archiveIdentifierFrom(url);
  if (!identifier) {
    throw new Error('This item has no Internet Archive identifier.');
  }
  const data = archiveMetadata(identifier);
  const metadata = data.metadata && typeof data.metadata === 'object' ? data.metadata : {};
  const files = Array.isArray(data.files) ? data.files : [];
  const videos = archiveVideoFiles(files);
  if (videos.length === 0) {
    throw new Error('No MP4 video files were found in this Internet Archive item.');
  }

  const title = archiveCleanText(metadata.title, identifier);
  const synopsis = archiveCleanText(metadata.description, '');
  const year = archiveYearFrom(metadata);
  const posterUrl = ARCHIVE_IMAGE_URL + encodeURIComponent(identifier);
  const groups = archiveGroupFiles(videos);
  const episodes = [];

  if (groups.length <= 1) {
    episodes.push({
      id: identifier,
      name: title,
      season: 0,
      episode: 0,
      data: identifier,
      posterUrl: posterUrl,
    });
  } else {
    for (let i = 0; i < groups.length; i++) {
      const first = groups[i][0];
      episodes.push({
        id: identifier + '::' + first.name,
        name: archiveTitleFromFile(first.name),
        season: 1,
        episode: i + 1,
        data: JSON.stringify({ id: identifier, file: first.name }),
        posterUrl: posterUrl,
      });
    }
  }

  return {
    title: title,
    backdropUrl: posterUrl,
    posterUrl: posterUrl,
    synopsis: synopsis,
    year: year,
    rating: null,
    type: groups.length > 1 ? 'TvSeries' : 'Movie',
    episodes: episodes,
  };
}

function loadLinks(addon, episodeData) {
  let raw = String(episodeData === undefined || episodeData === null ? '' : episodeData).trim();
  if (!raw) {
    throw new Error('This episode has no Internet Archive data.');
  }

  let identifier = '';
  let wantedFile = '';
  if (raw.charAt(0) === '{') {
    const parsed = JSON.parse(raw);
    identifier = String(parsed.id || parsed.identifier || '').trim();
    wantedFile = String(parsed.file || '').trim();
  } else {
    identifier = archiveIdentifierFrom(raw);
  }
  if (!identifier) {
    throw new Error('This episode has no Internet Archive identifier.');
  }

  const data = archiveMetadata(identifier);
  const files = Array.isArray(data.files) ? data.files : [];
  let videos = archiveVideoFiles(files);
  if (videos.length === 0) {
    throw new Error('No MP4 stream files were found in this Internet Archive item.');
  }

  const groups = archiveGroupFiles(videos);
  if (wantedFile) {
    let matchedGroup = null;
    for (let i = 0; i < groups.length; i++) {
      for (let j = 0; j < groups[i].length; j++) {
        if (groups[i][j].name === wantedFile) {
          matchedGroup = groups[i];
          break;
        }
      }
      if (matchedGroup) break;
    }
    if (matchedGroup) {
      videos = matchedGroup;
    } else {
      videos = videos.filter(function (file) {
        return file.name === wantedFile;
      });
    }
  } else if (groups.length > 1) {
    videos = archiveBestGroup(groups);
  }

  videos.sort(function (a, b) {
    return archiveHeightOf(b) - archiveHeightOf(a) || archiveSizeOf(b) - archiveSizeOf(a);
  });

  const seen = {};
  const links = [];
  for (let i = 0; i < videos.length; i++) {
    const file = videos[i];
    const quality = archiveQualityLabel(file);
    const url = ARCHIVE_DOWNLOAD_URL + encodeURIComponent(identifier) + '/' + archiveEncodePath(file.name);
    if (seen[url]) continue;
    seen[url] = true;
    links.push({
      source: 'Internet Archive',
      name: quality + ' MP4',
      url: url,
      quality: quality,
      referer: ARCHIVE_DETAILS_URL + identifier,
      headers: {},
      isM3u8: false,
      isDash: false,
      subtitles: [],
    });
  }

  if (links.length === 0) {
    throw new Error('No MP4 stream links were found for this Internet Archive item.');
  }
  return links;
}

const addon = { getMainPage, search, load, loadLinks };
