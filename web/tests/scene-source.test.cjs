const test = require('node:test');
const assert = require('node:assert/strict');
const { load, storage } = require('./load.cjs');
const { parseRelease, matchRelease } = load('lib/sceneSource.ts');
const plain = value => JSON.parse(JSON.stringify(value));

test('only movies and shows are recognized, preserving years in names and stripping episode dates', () => {
  assert.deepEqual(plain(parseRelease('1984.1984.1080p.BluRay', ['HD', 'Movies'])),
    { type: 'movie', title: '1984', year: 1984 });
  assert.deepEqual(plain(parseRelease('The Day 2026 S01E04 1080p WEB', ['TV'])),
    { type: 'tv', title: 'The Day', year: 2026 });
  assert.deepEqual(plain(parseRelease('Match Of The Day 2026 12 30 1080p HDTV', ['TV'])),
    { type: 'tv', title: 'Match Of The Day' });
  assert.equal(parseRelease('Application 2026 x64', ['Applications']), null);
  assert.equal(parseRelease('Unexpected', ['TV']), null);
});

test('the right release beats close alternatives and adult or unrelated matches are skipped', () => {
  const film = parseRelease('The Rope Curse 4 Kuntilanak 2026 1080p', ['Movies']);
  const exact = { id: 5, title: 'The Rope Curse 4: Kuntilanak', release_date: '2026-05-01' };
  const wrong = [{ ...exact, adult: true }, { ...exact, release_date: '1989-01-01' },
    { ...exact, title: 'Rope Curse 4' }];
  assert.equal(matchRelease(film, wrong), undefined);
  assert.equal(matchRelease(film, [...wrong, { ...exact, id: 2, release_date: '2025-12-01' }, exact]), 5);
});

test('both catalogs use one feed, combine duplicate releases and hydrate localized TMDB cards', async () => {
  const rows = require('../lib/defaultCatalogs.json').filter(c => c.id.startsWith('scnsrc_'));
  const calls = [];
  const items = [
    ['Movies', 'Kung Fu Soccer 2026 2160p'], ['TV', 'The Brokenwood Mysteries S12E05'],
    ['Movies', 'Kung Fu Soccer 2026 1080p'], ['TV', 'The.Brokenwood.Mysteries.S12E06']
  ];
  class DOMParser {
    parseFromString(xml, mime) {
      assert.equal(mime, 'application/xml');
      assert.equal(xml, '<rss/>');
      return { querySelectorAll: () => items.map(([category, title]) => ({
        querySelector: () => ({ textContent: title }), querySelectorAll: () => [{ textContent: category }]
      })) };
    }
  }
  let feeds = 0;
  const api = load('lib/tmdb.ts', {
    './config': { config: {} }, './storage': storage(), './metadata/anizip': {}, './metadata/dispatcher': {},
    './mediaImages': { tmdbImageUrl: () => '' }, './http': {
      proxiedUrl: url => url, textRequest: async url => {
        assert.equal(url, 'https://www.scnsrc.me/feed/');
        feeds++;
        return '<rss/>';
      },
      jsonRequest: async raw => {
        const url = new URL(raw);
        calls.push(url);
        if (url.pathname.endsWith('/search/movie')) return { results: [{ id: 8, title: 'Kung Fu Soccer', release_date: '2026' }] };
        if (url.pathname.endsWith('/search/tv')) return { results: [{ id: 9, name: 'The Brokenwood Mysteries' }] };
        assert.equal(url.searchParams.get('language'), 'es-ES');
        return url.pathname.endsWith('/movie/8') ? { id: 8, title: 'Película' } : { id: 9, name: 'Serie' };
      }
    }
  }, { DOMParser, window: { location: { origin: 'https://web.invalid' } } });
  const result = await Promise.all(rows.map(row => api.loadCatalog(row, 'es-ES')));
  assert.deepEqual(plain(result.map(row => row.items.map(item => [item.mediaType, item.title]))),
    [[['movie', 'Película']], [['tv', 'Serie']]]);
  assert.equal(feeds, 1);
  assert.equal(calls.length, 4);
  assert.equal(calls.find(url => url.pathname.endsWith('/search/movie')).searchParams.get('year'), '2026');
});
