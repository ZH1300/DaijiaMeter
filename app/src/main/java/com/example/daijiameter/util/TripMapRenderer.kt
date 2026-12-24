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
    background: #F6F1EC;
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
  var state = { track: [], current: null, accuracy: 0 };
  var tiles = {};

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
    ctx.fillStyle = '#F6F1EC';
    ctx.fillRect(0, 0, W, H);
    ctx.strokeStyle = 'rgba(138, 127, 120, 0.14)';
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
      img.onload = function() {
        rec.loaded = true;
        render();
      };
      img.onerror = function() {
        rec.failed = true;
      };
      var srv = 1 + ((tx + ty) % 4);
      img.src = 'https://webrd0' + srv + '.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x=' + tx + '&y=' + ty + '&z=' + z;
    }
    if (rec.loaded) {
      ctx.drawImage(rec.img, dx, dy, 256, 256);
    }
  }

  function render() {
    if (W <= 0 || H <= 0) return;

    drawGridBackground();

    var rawPoints = [];
    for (var i = 0; i < state.track.length; i++) {
      var p = state.track[i];
      rawPoints.push(wgs84ToGcj02(p[0], p[1]));
    }

    var cur = null;
    if (state.current) {
      cur = wgs84ToGcj02(state.current.lat, state.current.lng);
    } else if (rawPoints.length > 0) {
      // 兜底：有轨迹点但 current 为空时，用最后一个轨迹点表示当前位置
      cur = rawPoints[rawPoints.length - 1];
    }

    var allPoints = rawPoints.slice();
    if (cur) allPoints.push(cur);

    if (allPoints.length === 0) {
      ctx.fillStyle = '#574F49';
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
        ctx.lineTo(pj[0], pj[1]);
      }
      ctx.strokeStyle = '#FF6D00';
      ctx.lineWidth = 4.5;
      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';
      ctx.stroke();
    }

    if (rawPoints.length >= 1) {
      var ps = screenPos(rawPoints[0]);
      ctx.beginPath();
      ctx.arc(ps[0], ps[1], 5.5, 0, Math.PI * 2);
      ctx.fillStyle = '#FFFFFF';
      ctx.fill();
      ctx.lineWidth = 2.5;
      ctx.strokeStyle = '#FF6D00';
      ctx.stroke();
    }

    if (cur) {
      var pc = screenPos(cur);
      var mpp = metersPerPixel(centerLat, z);
      var acc = state.accuracy > 0 ? state.accuracy : 10;
      var r = acc / mpp;
      r = Math.max(8, Math.min(85, r));

      ctx.beginPath();
      ctx.arc(pc[0], pc[1], r, 0, Math.PI * 2);
      ctx.fillStyle = 'rgba(255, 109, 0, 0.14)';
      ctx.fill();

      ctx.beginPath();
      ctx.arc(pc[0], pc[1], 10, 0, Math.PI * 2);
      ctx.fillStyle = '#FFFFFF';
      ctx.fill();

      ctx.beginPath();
      ctx.arc(pc[0], pc[1], 6.5, 0, Math.PI * 2);
      ctx.fillStyle = '#FF6D00';
      ctx.fill();
    }
  }

  window.updateTrip = function(data) {
    state.track = data.track || [];
    state.current = data.current || null;
    state.accuracy = data.accuracy || 0;
    render();
  };

  window.onresize = function() {
    resize();
    render();
  };

  resize();
  render();
})();
</script>
</body>
</html>
""".trimIndent()
}