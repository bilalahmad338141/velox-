'use strict';
const VeloxTrip = (() => {
  const units = {
    kmh: {label:'km/h', scale:3.6, limit:280, distance:'km', divisor:1000},
    mph: {label:'mph', scale:2.236936292, limit:180, distance:'mi', divisor:1609.344},
    ms: {label:'m/s', scale:1, limit:80, distance:'km', divisor:1000}
  };
  const maxGap = 15000;
  function create(start = Date.now()) {
    return {start, duration:0, distance:0, max:0, speed:null, altitude:null,
      heading:null, accuracy:null, anchor:null, lastTime:0, fixes:0};
  }
  function noFix(trip) {
    Object.assign(trip, {speed:null, altitude:null, heading:null, accuracy:null, anchor:null});
  }
  function accept(trip, position, metres, now = Date.now()) {
    const {latitude, longitude, accuracy, altitude, heading, speed} = position.coords;
    const time = position.timestamp;
    if (![latitude,longitude,time,accuracy].every(Number.isFinite) || Math.abs(latitude)>90 ||
        Math.abs(longitude)>180 || accuracy<0 || time<=trip.lastTime || time<trip.start-1000 ||
        now-time>maxGap || time>now+1000) return false;
    const gap = time-trip.lastTime;
    trip.lastTime = time;
    if (accuracy>65) { noFix(trip); trip.accuracy=accuracy; return false; }
    const point = {latitude,longitude,time,accuracy};
    const anchor = trip.anchor;
    const seconds = anchor ? (time-anchor.time)/1000 : 0;
    const sensor = Number.isFinite(speed) && speed>=0 && speed<=150 ? speed : null;
    let derived = null;
    if (!anchor || gap>maxGap) {
      trip.anchor=point;
    } else {
      const distance = metres(anchor.latitude,anchor.longitude,latitude,longitude);
      const threshold = Math.max(2, (accuracy+anchor.accuracy)*.5);
      if (distance/seconds>150) return false;
      if (distance>=threshold && (sensor===null || sensor>.35)) {
        trip.distance+=distance;
        derived=distance/seconds;
        trip.anchor=point;
      } else {
        derived=0;
        if (sensor!==null && sensor<=.35) trip.anchor=point;
      }
    }
    trip.speed=sensor ?? derived;
    trip.max=Math.max(trip.max,trip.speed ?? 0);
    trip.altitude=Number.isFinite(altitude) ? altitude : null;
    trip.heading=Number.isFinite(heading) && heading>=0 && trip.speed>.5 ? heading : null;
    trip.accuracy=accuracy;
    trip.fixes++;
    return true;
  }
  function summary(trip,end=Date.now()) {
    const duration=Math.max(0,end-trip.start);
    return {start:trip.start,duration,distance:trip.distance,max:trip.max,
      average:duration>0 ? trip.distance*1000/duration : 0};
  }
  async function kernel() {
    if (window.VeloxAndroid) return (a,b,c,d)=>window.VeloxAndroid.metres(a,b,c,d);
    const response=await fetch('ui/segment.wasm');
    if (!response.ok) throw new Error('Distance module unavailable');
    const {instance}=await WebAssembly.instantiate(await response.arrayBuffer(), {env:Math});
    return instance.exports.metres;
  }
  return {units,maxGap,create,noFix,accept,summary,kernel};
})();
if (typeof module!=='undefined') module.exports=VeloxTrip;
