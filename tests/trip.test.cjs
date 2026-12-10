const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const T = require('../ui/trip.js');
const kernel = new WebAssembly.Instance(new WebAssembly.Module(
  fs.readFileSync(path.join(__dirname,'../ui/segment.wasm'))), {env:Math}).exports.metres;
const start = 1_000_000;
function fix(trip, delta, longitude, speed = null, accuracy = 3) {
  const timestamp = start+delta;
  return T.accept(trip, {timestamp,coords:{latitude:0, longitude, speed, accuracy}}, kernel, timestamp);
}
test('missing speed is derived after a second fix and a date-line crossing stays local', () => {
  const trip=T.create(start);
  fix(trip,0,179.9999);
  assert.equal(trip.speed,null);
  fix(trip,2000,-179.9999);
  assert.ok(trip.distance>22 && trip.distance<23);
  assert.equal(trip.speed,trip.distance/2);
  assert.equal(T.summary(trip,start+4000).average,trip.distance/4);
});
test('stale fixes, weak accuracy and long gaps do not add phantom distance', () => {
  const trip=T.create(start);
  fix(trip,0,0,0);
  assert.equal(fix(trip,-500,1),false);
  assert.equal(fix(trip,1000,1,null,90),false);
  fix(trip,2000,1.1,0);
  fix(trip,3000,1.100001,0);
  fix(trip,40000,1.2,0);
  assert.equal(trip.distance,0);
});
test('slow displacement can accumulate over many valid fixes', () => {
  const trip=T.create(start);
  for(let i=0;i<=22;i++) fix(trip,i*1000,i*.00001,null,20);
  assert.ok(trip.distance>=20);
});
