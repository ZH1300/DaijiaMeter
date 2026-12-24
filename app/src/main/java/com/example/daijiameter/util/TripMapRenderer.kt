package com.example.daijiameter.util

object TripMapRenderer {

    val HTML: String = """
<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
<style>
  html, body {
    margin: 0;
    padding: 0;
    width: 100%;
    height: 100%;
    overflow: hidden;
    background: #F4E8E0;
  }
  canvas {
    display: block;
    width: 100%;
    height: 100%;
  }
</style>
</head>
<body>
<canvas id="mapCanvas"></canvas>
<script>
(function() {
  var canvas = document.getElementById('mapCanvas');
  var ctx = canvas.getContext('2d');
  var dpr = window.devicePixelRatio || 1;
  var W = 0, H = 0;
  var state = {
    track: [],
    current: null,
    accuracy: 0,
    theme: {
      dark: false,
      bg: '#F4E8E0',
      grid: 'rgba(143,129,120,0.25)',
      line: '#C25100',
      start: '#1E8E3E',
      end: '#C25100',
      text: '#5E534C',
      markerRing: '#FFF9F5',
      accentSoft: 'rgba(194,81,0,0.18)',
      tileOverlay: 'rgba(0,0,0,0)'
    }
  };
  var tiles = {};
  var tileOrder = [];
  var renderPending = false;
  var raf = window.requestAnimationFrame || function(fn) { return setTimeout(fn, 16); };

  function scheduleRender() {
    if (renderPending) return;
    renderPending = true;
    raf(function() {
      renderPending = false;
      render();
    });
  }

  var PI = Math.PI;
  var A = 6378245.0;
  var EE = 0.00669342162296594323;

  function outOfChina(lat, lng) {
    return (lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271);
  }

  function transformLat(x, y) {
    var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * Math.sqrt(Math.abs(x));
    ret += (20.0 * Math.sin(6.0 * x * PI) + 20.0 * Math.sin(2.0 * x * PI)) * 2.0 / 3.0;
    ret += (20.0 * Math.sin(y * PI) + 40.0 * Math.sin(y / 3.0 * PI)) * 2.0 / 3.0;
    ret += (160.0 * Math.sin(y / 12.0 * PI) + 320.0 * Math.sin(y * PI / 30.0)) * 2.0 / 3.0;
    return ret;
  }

  function transformLng(x, y) {
    var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * Math.sqrt(Math.abs(x));
    ret += (20.0 * Math.sin(6.0 * x * PI) + 20.0 * Math.sin(2.0 * x * PI)) * 2.0 / 3.0;
    ret += (20.0 * Math.sin(x * PI) + 40.0 * Math.sin(x / 3.0 * PI)) * 2.0 / 3.0;
    ret += (150.0 * Math.sin(x / 12.0 * PI) + 300.0 * Math.sin(x / 30.0 * PI)) * 2.0 / 3.0;
    return ret;
  }

  function wgs84ToGcj02(lat, lng) {
    if (outOfChina(lat, lng)) return [lat, lng];
    var dLat = transformLat(lng - 105.0, lat - 35.0);
    var dLng = transformLng(lng - 105.0, lat - 35.0);
    var radLat = lat / 180.0 * PI;
    var magic = Math.sin(radLat);
    magic = 1 - EE * magic * magic;
    var sqrtMagic = Math.sqrt(magic);
    dLat = (dLat * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * PI);
    dLng = (dLng * 180.0) / (A / sqrtMagic * Math.cos(radLat) * PI);
    return [lat + dLat, lng + dLng];
  }

  function resize() {
    var rect = canvas.getBoundingClientRect();
    W = Math.max(1, Math.round(rect.width));
    H = Math.max(1, Math.round(rect.height));
    canvas.width = Math.round(W * dpr);
    canvas.height = Math.round(H * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  }

  function worldSize(z) {
    return 256 * Math.pow(2, z);
  }

  function lngToWorldX(lng, z) {
    return (lng + 180.0) / 360.0 * worldSize(z);
  }

  function latToWorldY(lat, z) {
    var rad = lat * PI / 180.0;
    var y = (1.0 - Math.log(Math.tan(rad) + 1.0 / Math.cos(rad)) / PI) / 2.0;
    return y * worldSize(z);
  }

  function metersPerPixel(lat, z) {
    return 156543.03392 * Math.cos(lat * PI / 180.0) / Math.pow(2, z);
  }

  function chooseZoom(points) {
    if (points.length <= 1) return 16;
    var minLat = points[0][0], maxLat = points[0][0];
    var minLng = points[0][1], maxLng = points[0][1];
    for (var i = 1; i < points.length; i++) {
      minLat = Math.min(minLat, points[i][0]);
      maxLat = Math.max(maxLat, points[i][0]);
      minLng = Math.min(minLng, points[i][1]);
      maxLng = Math.max(maxLng, points[i][1]);
    }
    for (var z = 17; z >= 11; z--) {
      var x1 = lngToWorldX(minLng, z);
      var x2 = lngToWorldX(maxLng, z);
      var y1 = latToWorldY(maxLat, z);
      var y2 = latToWorldY(minLat, z);
      var spanX = Math.abs(x2 - x1);
      var spanY = Math.abs(y2 - y1);
      if (spanX <= W * 0.72 && spanY <= H * 0.72) {
        return z;
      }
    }
    return 11;
  }

  function drawGridBackground() {
    ctx.fillStyle = state.theme.bg;
    ctx.fillRect(0, 0, W, H);
    ctx.strokeStyle = state.theme.grid;
    ctx.lineWidth = 1;
    var step = 56;
    for (var x = 0; x <= W; x += step) {
      ctx.beginPath();
      ctx.moveTo(x + 0.5, 0);
      ctx.lineTo(x + 0.5, H);
      ctx.stroke();
    }
    for (var y = 0; y <= H; y += step) {
      ctx.beginPath();
      ctx.moveTo(0, y + 0.5);
      ctx.lineTo(W, y + 0.5);
      ctx.stroke();
    }
  }

  function drawTileIfNeeded(z, tx, ty, dx, dy) {
    var key = z + '_' + tx + '_' + ty;
    var rec = tiles[key];
    if (!rec) {
      var img = new Image();
      rec = { img: img, loaded: false, failed: false };
      tiles[key] = rec;
      tileOrder.push(key);
      if (tileOrder.length > 80) {
        var oldKey = tileOrder.shift();
        if (oldKey && oldKey !== key) {
          delete tiles[oldKey];
        }
      }
      img.onload = function() {
        rec.loaded = true;
        scheduleRender();
      };
      img.onerror = function() {
        rec.failed = true;
      };
      var srv = 1 + ((tx + ty) % 4);
      img.src = 'https://webrd0' + srv + '.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x=' + tx + '&y=' + ty + '&z=' + z;
    }
    if (rec.loaded) {
      ctx.drawImage(rec.img, dx, dy, 256, 256);
      if (state.theme.dark) {
        ctx.fillStyle = state.theme.tileOverlay;
        ctx.fillRect(dx, dy, 256, 256);
      }
    }
  }

  function render() {
    if (W <= 0 || H <= 0) return;

    drawGridBackground();

    var rawPoints = [];
    for (var i = 0; i < state.track.length; i++) {
      var p = state.track[i];
      var g = wgs84ToGcj02(p[0], p[1]);
      rawPoints.push([g[0], g[1], p[2] ? 1 : 0]);
    }

    var cur = null;
    if (state.current) {
      var c = wgs84ToGcj02(state.current.lat, state.current.lng);
      cur = [c[0], c[1], 0];
    } else if (rawPoints.length > 0) {
      cur = rawPoints[rawPoints.length - 1];
    }

    var allPoints = rawPoints.slice();
    if (cur) allPoints.push(cur);

    if (allPoints.length === 0) {
      ctx.fillStyle = state.theme.text;
      ctx.font = '14px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('正在获取 GPS 定位...', W / 2, H / 2);
      return;
    }

    var z = chooseZoom(allPoints);
    var minLat = allPoints[0][0], maxLat = allPoints[0][0];
    var minLng = allPoints[0][1], maxLng = allPoints[0][1];
    for (var k = 1; k < allPoints.length; k++) {
      minLat = Math.min(minLat, allPoints[k][0]);
      maxLat = Math.max(maxLat, allPoints[k][0]);
      minLng = Math.min(minLng, allPoints[k][1]);
      maxLng = Math.max(maxLng, allPoints[k][1]);
    }

    var centerLat = (minLat + maxLat) / 2.0;
    var centerLng = (minLng + maxLng) / 2.0;
    var centerX = lngToWorldX(centerLng, z);
    var centerY = latToWorldY(centerLat, z);
    var originX = centerX - W / 2.0;
    var originY = centerY - H / 2.0;

    var startTx = Math.floor(originX / 256);
    var endTx = Math.floor((originX + W) / 256);
    var startTy = Math.floor(originY / 256);
    var endTy = Math.floor((originY + H) / 256);
    var maxTile = Math.pow(2, z) - 1;

    for (var tx = startTx; tx <= endTx; tx++) {
      for (var ty = startTy; ty <= endTy; ty++) {
        if (ty < 0 || ty > maxTile) continue;
        var wrappedTx = ((tx % (maxTile + 1)) + (maxTile + 1)) % (maxTile + 1);
        var dx = tx * 256 - originX;
        var dy = ty * 256 - originY;
        drawTileIfNeeded(z, wrappedTx, ty, dx, dy);
      }
    }

    function screenPos(pt) {
      var wx = lngToWorldX(pt[1], z);
      var wy = latToWorldY(pt[0], z);
      return [wx - originX, wy - originY];
    }

    if (rawPoints.length >= 2) {
      ctx.beginPath();
      var p0 = screenPos(rawPoints[0]);
      ctx.moveTo(p0[0], p0[1]);
      for (var j = 1; j < rawPoints.length; j++) {
        var pj = screenPos(rawPoints[j]);
        if (rawPoints[j][2]) {
          ctx.moveTo(pj[0], pj[1]);
        } else {
          ctx.lineTo(pj[0], pj[1]);
        }
      }
      ctx.strokeStyle = state.theme.line;
      ctx.lineWidth = 4.5;
      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';
      ctx.stroke();
    }

    if (rawPoints.length >= 1) {
      var ps = screenPos(rawPoints[0]);
      ctx.beginPath();
      ctx.arc(ps[0], ps[1], 5.5, 0, Math.PI * 2);
      ctx.fillStyle = state.theme.start;
      ctx.fill();
      ctx.lineWidth = 2.5;
      ctx.strokeStyle = state.theme.markerRing;
      ctx.stroke();

      var pe = screenPos(rawPoints[rawPoints.length - 1]);
      var same = Math.abs(ps[0] - pe[0]) < 1 && Math.abs(ps[1] - pe[1]) < 1;
      ctx.beginPath();
      ctx.arc(pe[0], pe[1], same ? 3 : 5.5, 0, Math.PI * 2);
      ctx.fillStyle = state.theme.end;
      ctx.fill();
      ctx.lineWidth = 2;
      ctx.strokeStyle = state.theme.markerRing;
      ctx.stroke();
    }

    if (cur) {
      var pc = screenPos(cur);
      var mpp = metersPerPixel(centerLat, z);
      var acc = state.accuracy > 0 ? state.accuracy : 10;
      var r = Math.max(8, Math.min(85, acc / mpp));

      ctx.beginPath();
      ctx.arc(pc[0], pc[1], r, 0, Math.PI * 2);
      ctx.fillStyle = state.theme.accentSoft;
      ctx.fill();

      ctx.beginPath();
      ctx.arc(pc[0], pc[1], 10, 0, Math.PI * 2);
      ctx.fillStyle = state.theme.markerRing;
      ctx.fill();

      ctx.beginPath();
      ctx.arc(pc[0], pc[1], 6.5, 0, Math.PI * 2);
      ctx.fillStyle = state.theme.line;
      ctx.fill();
    }

    ctx.font = '11px sans-serif';
    ctx.textAlign = 'left';
    ctx.fillStyle = state.theme.text;
    ctx.beginPath();
    ctx.arc(16, 14, 4, 0, Math.PI * 2);
    ctx.fillStyle = state.theme.start;
    ctx.fill();
    ctx.fillStyle = state.theme.text;
    ctx.fillText('起点', 24, 18);
    ctx.beginPath();
    ctx.arc(66, 14, 4, 0, Math.PI * 2);
    ctx.fillStyle = state.theme.end;
    ctx.fill();
    ctx.fillStyle = state.theme.text;
    ctx.fillText('终点', 74, 18);
  }

  window.setTheme = function(theme) {
    if (theme) {
      for (var key in theme) {
        if (Object.prototype.hasOwnProperty.call(theme, key)) {
          state.theme[key] = theme[key];
        }
      }
    }
    scheduleRender();
  };

  window.updateTrip = function(data) {
    state.track = data.track || [];
    state.current = data.current || null;
    state.accuracy = data.accuracy || 0;
    scheduleRender();
  };

  window.onresize = function() {
    resize();
    scheduleRender();
  };

  resize();
  scheduleRender();
  window.addEventListener('load', function() {
    resize();
    scheduleRender();
  });
})();
</script>
</body>
</html>
""".trimIndent()
}