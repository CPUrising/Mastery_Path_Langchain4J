// 学习路径封面。山脊按画布宽度铺开，日轮、松树和山径保留各自的比例。
(() => {
  const canvas = document.getElementById("landscape");
  const ctx = canvas.getContext("2d");
  if (!ctx) return;

  function draw() {
    const width = canvas.clientWidth;
    const height = canvas.clientHeight;
    if (!width || !height) return;
    const scale = Math.min(window.devicePixelRatio || 1, 2);
    canvas.width = width * scale;
    canvas.height = height * scale;
    ctx.scale(scale, scale);
    const sky = ctx.createLinearGradient(0, 0, 0, height);
    sky.addColorStop(0, "#c4e6df");
    sky.addColorStop(.58, "#fff3c9");
    sky.addColorStop(1, "#f5ce92");
    ctx.fillStyle = sky;
    ctx.fillRect(0, 0, width, height);
    ctx.fillStyle = "#fffbd7";
    ctx.beginPath();
    ctx.arc(.79 * width, height * .32, Math.min(height * .17, width * .09), 0, Math.PI * 2);
    ctx.fill();

    let seed = 41;
    function random() {
      seed = seed * 16807 % 2147483647;
      return seed / 2147483647;
    }

    function pine(x, y, size) {
      ctx.beginPath();
      ctx.moveTo(x, y - size);
      for (const side of [1, -1]) {
        for (let i = 1; i <= 5; i++) {
          const level = side === 1 ? i : 6 - i;
          const span = side * size * (.04 + level * .026);
          const base = y - size * (1 - level * .2);
          if (side === -1) ctx.lineTo(x + span, base);
          ctx.lineTo(x + span * .52, base - size * .19);
          if (side === 1) ctx.lineTo(x + span, base);
        }
      }
      ctx.fill();
    }

    function ridge(color, points, treeHeight = 0) {
      const path = new Path2D();
      path.moveTo(0, height);
      ctx.fillStyle = color;
      for (let i = 1; i < points.length; i++) {
        const [x0, y0] = points[i - 1];
        const [x1, y1] = points[i];
        for (let x = x0 * width; x < x1 * width; x += 2) {
          const t = (x / width - x0) / (x1 - x0);
          const y = height * (y0 + t * (y1 - y0)) + random() * 2;
          path.lineTo(x, y);
          if (treeHeight && random() < .64) pine(x, y + 3, 5 + treeHeight * random());
        }
      }
      path.lineTo(width, height * points.at(-1)[1]);
      path.lineTo(width, height);
      ctx.fill(path);
    }

    ridge("#b2cec1", [[0,.5],[.47,.38],[.52,.46],[.63,.24],[.69,.39],[.72,.35],[.78,.5],[.86,.34],[.89,.38],[1,.17]]);
    ridge("#85b6aa", [[0,.68],[.38,.55],[.54,.27],[.58,.35],[.6,.33],[.68,.52],[.73,.49],[.8,.57],[.92,.34],[1,.41]]);
    ridge("#579387", [[0,.75],[.37,.47],[.48,.57],[.56,.5],[.68,.64],[.77,.57],[.8,.61],[.94,.45],[1,.52]], 5);
    ridge("#32766b", [[0,.92],[.42,.63],[.54,.72],[.66,.68],[.74,.76],[.81,.69],[.85,.7],[1,.52]], 15);
    ridge("#1e554e", [[0,1],[.43,.88],[.51,.79],[.55,.8],[.63,.88],[.72,.91],[.89,.78],[1,.68]], 26);

    ctx.save();
    ctx.scale(width / 1000, height / 250);
    ctx.fillStyle = "#8aac77";
    ctx.fill(new Path2D("M410 250 Q625 202 711 152 Q745 134 805 184 Q880 230 1000 246 V250Z"));
    ctx.fillStyle = "#52866a";
    ctx.fill(new Path2D("M740 146 Q789 158 810 200 Q836 229 950 250 H680 Q830 194 740 146Z"));
    ctx.fillStyle = "#f4d396";
    ctx.fill(new Path2D("M728 147 C692 170 791 169 714 192 S642 226 681 250 H616 Q588 215 699 190 C773 169 683 174 728 147"));
    ctx.restore();

    const summit = width * .73;
    ctx.fillStyle = "#20493d";
    ctx.fillRect(summit, .58 * height - 33, 1.5, 34);
    ctx.fillStyle = "#d36139";
    ctx.beginPath();
    ctx.moveTo(summit, .58 * height - 33);
    ctx.lineTo(summit + 20, .58 * height - 27);
    ctx.lineTo(summit, .58 * height - 21);
    ctx.fill();
    ctx.fillStyle = "#16483f";
    for (let i = 0; i < 38; i++) {
      const offset = random() * .15;
      pine(width * (1 - offset), height + 12, (.15 - offset) * 520 + random() * 54);
    }
    ctx.strokeStyle = "#3e7166";
    for (const [x, y] of [[.62,.17],[.65,.14],[.67,.2]]) {
      ctx.beginPath();
      ctx.moveTo(width * x - 6, height * y);
      ctx.quadraticCurveTo(width * x, height * y, width * x, height * y + 3);
      ctx.quadraticCurveTo(width * x + 2, height * y - 1, width * x + 7, height * y - 2);
      ctx.stroke();
    }
  }
  new ResizeObserver(draw).observe(canvas);
})();
