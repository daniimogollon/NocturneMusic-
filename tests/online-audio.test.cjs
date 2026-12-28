const assert = require('node:assert/strict');
const {normalize, unique} = require('../app/src/main/assets/nocturne-online.js');
const track = {titulo:'Mi canción', artista:'Danny', url:'https://example.org/mi-cancion.mp3', portada:'https://example.org/mi-portada.png'};
assert.equal(normalize(track).titulo, 'Mi canción');
for (const url of [
  'https://www.youtube.com/a.mp3',
  'https://rr2.googlevideo.com/a.mp3',
  'https://youtu.be/a.mp3',
  'http://example.org/song.mp3',
  'https://user:pass@example.org/a.mp3',
  'javascript:alert(1)',
  'https://example.org/watch?v=1'
]) assert.equal(normalize({...track,url}), null, url);
assert.equal(normalize({...track,portada:'javascript:alert(1)'}), null);
assert.equal(normalize({...track,titulo:''}), null);
assert.equal(unique([track,track,{url:'bad',titulo:'x'}]).length, 1);
console.log('Audio catalog validation passed');
