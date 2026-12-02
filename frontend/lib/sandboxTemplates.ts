// High-Fidelity Pre-Compiled Sandbox Games & Applications for Instant 60FPS Launch
export const ASTRA_SANDBOX_TEMPLATES: Record<
  string,
  { title: string; html: string; announcement: string }
> = {
  snake: {
    title: "NEON CYBERPUNK SNAKE",
    announcement: "Synthesized and launched Neon Cyberpunk Snake in live sandbox stage, Sir! Use Arrow keys to navigate.",
    html: `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<title>Neon Cyberpunk Snake</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body {
    background: #030712;
    color: #00f0ff;
    font-family: 'Segoe UI', system-ui, sans-serif;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    height: 100vh;
    overflow: hidden;
  }
  .hud {
    display: flex;
    gap: 24px;
    margin-bottom: 12px;
    font-size: 14px;
    font-weight: 800;
    letter-spacing: 2px;
    text-transform: uppercase;
  }
  .hud span { color: #ff007f; text-shadow: 0 0 10px #ff007f; }
  .canvas-box {
    position: relative;
    padding: 3px;
    border-radius: 12px;
    background: linear-gradient(135deg, #00f0ff, #ff007f);
    box-shadow: 0 0 35px rgba(0, 240, 255, 0.35);
  }
  canvas {
    display: block;
    background: #070d1e;
    border-radius: 10px;
  }
  .overlay {
    position: absolute;
    inset: 0;
    background: rgba(3, 7, 18, 0.88);
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    border-radius: 10px;
  }
  .overlay h1 { font-size: 28px; color: #ff007f; text-shadow: 0 0 20px #ff007f; margin-bottom: 12px; }
  .overlay p { font-size: 12px; color: #38bdf8; margin-bottom: 20px; }
  .btn {
    padding: 10px 24px;
    border-radius: 8px;
    background: #00f0ff;
    color: #030712;
    font-weight: 800;
    font-size: 13px;
    border: none;
    cursor: pointer;
    box-shadow: 0 0 20px rgba(0, 240, 255, 0.6);
  }
  .btn:hover { background: #ff007f; color: #fff; box-shadow: 0 0 25px rgba(255, 0, 127, 0.8); }
</style>
</head>
<body>
  <div class="hud">
    <div>SCORE: <span id="scoreVal">0</span></div>
    <div>HIGH: <span id="highVal">0</span></div>
    <div>ASTRA // 60FPS</div>
  </div>
  <div class="canvas-box">
    <canvas id="gameCanvas" width="480" height="480"></canvas>
    <div id="startScreen" class="overlay">
      <h1>NEON SNAKE</h1>
      <p>USE ARROW KEYS OR WASD TO NAVIGATE</p>
      <button class="btn" id="startBtn">INITIALIZE RUNTIME</button>
    </div>
  </div>
<script>
  const canvas = document.getElementById('gameCanvas');
  const ctx = canvas.getContext('2d');
  const scoreVal = document.getElementById('scoreVal');
  const highVal = document.getElementById('highVal');
  const startScreen = document.getElementById('startScreen');
  const startBtn = document.getElementById('startBtn');

  const GRID = 20;
  const COUNT = canvas.width / GRID;

  let snake = [];
  let dir = { x: 1, y: 0 };
  let nextDir = { x: 1, y: 0 };
  let food = { x: 15, y: 15 };
  let score = 0;
  let highScore = 0;
  let running = false;
  let lastTime = 0;
  let speedMs = 90;

  function resetGame() {
    snake = [
      { x: 10, y: 12 },
      { x: 9, y: 12 },
      { x: 8, y: 12 }
    ];
    dir = { x: 1, y: 0 };
    nextDir = { x: 1, y: 0 };
    score = 0;
    speedMs = 90;
    scoreVal.textContent = '0';
    spawnFood();
  }

  function spawnFood() {
    food = {
      x: Math.floor(Math.random() * COUNT),
      y: Math.floor(Math.random() * COUNT)
    };
    for (let seg of snake) {
      if (seg.x === food.x && seg.y === food.y) return spawnFood();
    }
  }

  window.addEventListener('keydown', (e) => {
    if (['ArrowUp', 'KeyW'].includes(e.code) && dir.y === 0) nextDir = { x: 0, y: -1 };
    else if (['ArrowDown', 'KeyS'].includes(e.code) && dir.y === 0) nextDir = { x: 0, y: 1 };
    else if (['ArrowLeft', 'KeyA'].includes(e.code) && dir.x === 0) nextDir = { x: -1, y: 0 };
    else if (['ArrowRight', 'KeyD'].includes(e.code) && dir.x === 0) nextDir = { x: 1, y: 0 };
  });

  function update() {
    dir = nextDir;
    const head = { x: snake[0].x + dir.x, y: snake[0].y + dir.y };

    if (head.x < 0 || head.x >= COUNT || head.y < 0 || head.y >= COUNT) {
      return gameOver();
    }
    for (let seg of snake) {
      if (seg.x === head.x && seg.y === head.y) return gameOver();
    }

    snake.unshift(head);

    if (head.x === food.x && head.y === food.y) {
      score += 10;
      scoreVal.textContent = score;
      if (score > highScore) {
        highScore = score;
        highVal.textContent = highScore;
      }
      speedMs = Math.max(50, 90 - Math.floor(score / 30) * 5);
      spawnFood();
    } else {
      snake.pop();
    }
  }

  function draw() {
    ctx.fillStyle = '#070d1e';
    ctx.fillRect(0, 0, canvas.width, canvas.height);

    ctx.strokeStyle = 'rgba(0, 240, 255, 0.04)';
    ctx.lineWidth = 1;
    for (let i = 0; i <= canvas.width; i += GRID) {
      ctx.beginPath(); ctx.moveTo(i, 0); ctx.lineTo(i, canvas.height); ctx.stroke();
      ctx.beginPath(); ctx.moveTo(0, i); ctx.lineTo(canvas.width, i); ctx.stroke();
    }

    ctx.shadowBlur = 18;
    ctx.shadowColor = '#ff007f';
    ctx.fillStyle = '#ff007f';
    ctx.fillRect(food.x * GRID + 2, food.y * GRID + 2, GRID - 4, GRID - 4);

    snake.forEach((seg, idx) => {
      ctx.shadowBlur = idx === 0 ? 20 : 10;
      ctx.shadowColor = idx === 0 ? '#00f0ff' : '#00b4d8';
      ctx.fillStyle = idx === 0 ? '#00f0ff' : '#00b4d8';
      ctx.fillRect(seg.x * GRID + 1, seg.y * GRID + 1, GRID - 2, GRID - 2);
    });
    ctx.shadowBlur = 0;
  }

  function gameLoop(timestamp) {
    if (!running) return;
    if (timestamp - lastTime > speedMs) {
      update();
      draw();
      lastTime = timestamp;
    }
    requestAnimationFrame(gameLoop);
  }

  function gameOver() {
    running = false;
    startScreen.style.display = 'flex';
    startScreen.querySelector('h1').textContent = 'SYSTEM OVERLOAD';
    startBtn.textContent = 'RE-ENGAGE RUNTIME';
  }

  startBtn.addEventListener('click', () => {
    resetGame();
    startScreen.style.display = 'none';
    running = true;
    lastTime = performance.now();
    requestAnimationFrame(gameLoop);
  });
</script>
</body>
</html>`
  },

  space_shooter: {
    title: "3D ASTRA STARFIGHTER",
    announcement: "Synthesized and launched 3D Astra Starfighter in live sandbox stage, Sir! Move with mouse/WASD and shoot with Space/Click.",
    html: `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<title>3D Astra Starfighter</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body {
    background: #02040a;
    color: #00f0ff;
    font-family: system-ui, sans-serif;
    height: 100vh;
    overflow: hidden;
  }
  #hud {
    position: absolute;
    top: 16px;
    left: 20px;
    right: 20px;
    display: flex;
    justify-content: space-between;
    font-size: 13px;
    font-weight: 800;
    letter-spacing: 2px;
    z-index: 10;
    pointer-events: none;
    text-shadow: 0 0 10px #00f0ff;
  }
  #hud span { color: #ff007f; text-shadow: 0 0 10px #ff007f; }
  #controls {
    position: absolute;
    bottom: 16px;
    left: 50%;
    transform: translateX(-50%);
    font-size: 11px;
    color: #38bdf8;
    letter-spacing: 1.5px;
    background: rgba(3, 7, 18, 0.65);
    padding: 6px 16px;
    border-radius: 20px;
    border: 1px solid rgba(0, 240, 255, 0.3);
    z-index: 10;
  }
</style>
<script src="https://cdnjs.cloudflare.com/ajax/libs/three.js/r128/three.min.js"></script>
</head>
<body>
  <div id="hud">
    <div>ASTRA SHIPSCORE: <span id="scoreVal">0</span></div>
    <div>HULL INTEGRITY: <span id="hullVal">100%</span></div>
  </div>
  <div id="controls">WASD / ARROW KEYS TO FLY · SPACE OR CLICK TO FIRE LASERS</div>
<script>
  let scene, camera, renderer;
  let player, stars;
  let lasers = [];
  let meteors = [];
  let score = 0;
  let hull = 100;
  const keys = {};

  function init() {
    scene = new THREE.Scene();
    scene.fog = new THREE.FogExp2(0x02040a, 0.008);

    camera = new THREE.PerspectiveCamera(65, window.innerWidth / window.innerHeight, 0.1, 1000);
    camera.position.set(0, 4, 10);
    camera.lookAt(0, 0, -10);

    renderer = new THREE.WebGLRenderer({ antialias: true });
    renderer.setSize(window.innerWidth, window.innerHeight);
    renderer.setPixelRatio(window.devicePixelRatio);
    document.body.appendChild(renderer.domElement);

    // Starfield
    const starGeo = new THREE.BufferGeometry();
    const starCount = 2000;
    const starPos = new Float32Array(starCount * 3);
    for (let i = 0; i < starCount * 3; i += 3) {
      starPos[i] = (Math.random() - 0.5) * 400;
      starPos[i + 1] = (Math.random() - 0.5) * 200;
      starPos[i + 2] = -Math.random() * 500;
    }
    starGeo.setAttribute('position', new THREE.BufferAttribute(starPos, 3));
    const starMat = new THREE.PointsMaterial({ color: 0x38bdf8, size: 0.8 });
    stars = new THREE.Points(starGeo, starMat);
    scene.add(stars);

    // Player Ship (Cyber Arrow)
    const shipGeo = new THREE.ConeGeometry(0.8, 2.5, 4);
    shipGeo.rotateX(Math.PI / 2);
    const shipMat = new THREE.MeshBasicMaterial({ color: 0x00f0ff, wireframe: true });
    player = new THREE.Mesh(shipGeo, shipMat);
    player.position.set(0, 0, 0);
    scene.add(player);

    // Ambient Lighting
    scene.add(new THREE.AmbientLight(0xffffff, 0.7));

    window.addEventListener('resize', onResize);
    window.addEventListener('keydown', (e) => {
      keys[e.code] = true;
      if (e.code === 'Space') fireLaser();
    });
    window.addEventListener('keyup', (e) => keys[e.code] = false);
    window.addEventListener('pointerdown', fireLaser);

    animate();
  }

  function fireLaser() {
    const geo = new THREE.CylinderGeometry(0.08, 0.08, 1.5);
    geo.rotateX(Math.PI / 2);
    const mat = new THREE.MeshBasicMaterial({ color: 0xff007f });
    const laserL = new THREE.Mesh(geo, mat);
    laserL.position.set(player.position.x - 0.5, player.position.y, player.position.z - 1);
    const laserR = new THREE.Mesh(geo, mat);
    laserR.position.set(player.position.x + 0.5, player.position.y, player.position.z - 1);
    scene.add(laserL);
    scene.add(laserR);
    lasers.push(laserL, laserR);
  }

  function spawnMeteor() {
    if (Math.random() > 0.07) return;
    const size = 0.8 + Math.random() * 1.2;
    const geo = new THREE.DodecahedronGeometry(size, 1);
    const mat = new THREE.MeshBasicMaterial({ color: 0xffaa00, wireframe: true });
    const meteor = new THREE.Mesh(geo, mat);
    meteor.position.set((Math.random() - 0.5) * 35, (Math.random() - 0.5) * 15, -120);
    meteor.rotation.set(Math.random() * 3, Math.random() * 3, 0);
    scene.add(meteor);
    meteors.push(meteor);
  }

  function onResize() {
    camera.aspect = window.innerWidth / window.innerHeight;
    camera.updateProjectionMatrix();
    renderer.setSize(window.innerWidth, window.innerHeight);
  }

  function animate() {
    requestAnimationFrame(animate);

    // Player Movement
    if (keys['KeyA'] || keys['ArrowLeft']) player.position.x = Math.max(-14, player.position.x - 0.25);
    if (keys['KeyD'] || keys['ArrowRight']) player.position.x = Math.min(14, player.position.x + 0.25);
    if (keys['KeyW'] || keys['ArrowUp']) player.position.y = Math.min(8, player.position.y + 0.2);
    if (keys['KeyS'] || keys['ArrowDown']) player.position.y = Math.max(-4, player.position.y - 0.2);

    // Starfield streaming
    const pos = stars.geometry.attributes.position.array;
    for (let i = 2; i < pos.length; i += 3) {
      pos[i] += 1.5;
      if (pos[i] > 10) pos[i] = -500;
    }
    stars.geometry.attributes.position.needsUpdate = true;

    // Lasers update
    for (let i = lasers.length - 1; i >= 0; i--) {
      lasers[i].position.z -= 3;
      if (lasers[i].position.z < -150) {
        scene.remove(lasers[i]);
        lasers.splice(i, 1);
      }
    }

    // Spawn & update meteors
    spawnMeteor();
    for (let i = meteors.length - 1; i >= 0; i--) {
      const m = meteors[i];
      m.position.z += 1.2;
      m.rotation.x += 0.02;
      m.rotation.y += 0.03;

      // Laser collision
      for (let j = lasers.length - 1; j >= 0; j--) {
        if (m.position.distanceTo(lasers[j].position) < 2) {
          scene.remove(m);
          scene.remove(lasers[j]);
          meteors.splice(i, 1);
          lasers.splice(j, 1);
          score += 25;
          document.getElementById('scoreVal').textContent = score;
          break;
        }
      }

      // Player collision
      if (m && m.position.distanceTo(player.position) < 2) {
        hull = Math.max(0, hull - 20);
        document.getElementById('hullVal').textContent = hull + '%';
        scene.remove(m);
        meteors.splice(i, 1);
      }

      if (m && m.position.z > 15) {
        scene.remove(m);
        meteors.splice(i, 1);
      }
    }

    renderer.render(scene, camera);
  }

  init();
</script>
</body>
</html>`
  },

  calculator: {
    title: "ASTRA QUANTUM CALCULATOR",
    announcement: "Synthesized and launched Astra Quantum Calculator in live sandbox stage, Sir!",
    html: `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<title>Astra Quantum Calculator</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body {
    background: #030712;
    color: #00f0ff;
    font-family: system-ui, -apple-system, sans-serif;
    display: flex;
    align-items: center;
    justify-content: center;
    height: 100vh;
  }
  .calc-box {
    width: 340px;
    background: rgba(10, 20, 36, 0.95);
    border: 1px solid rgba(0, 240, 255, 0.35);
    border-radius: 16px;
    padding: 24px;
    box-shadow: 0 0 40px rgba(0, 240, 255, 0.25);
  }
  .display {
    background: #020617;
    border: 1px solid rgba(56, 189, 248, 0.3);
    border-radius: 10px;
    padding: 16px;
    text-align: right;
    margin-bottom: 20px;
  }
  .display .sub { font-size: 11px; color: #64748b; height: 16px; }
  .display .main { font-size: 28px; font-weight: 800; color: #00f0ff; text-shadow: 0 0 10px rgba(0, 240, 255, 0.5); }
  .grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 10px; }
  button {
    padding: 16px;
    font-size: 16px;
    font-weight: 700;
    border-radius: 8px;
    border: 1px solid rgba(0, 240, 255, 0.2);
    background: rgba(15, 28, 50, 0.8);
    color: #38bdf8;
    cursor: pointer;
    transition: all 0.15s ease;
  }
  button:hover { background: rgba(0, 240, 255, 0.2); color: #fff; box-shadow: 0 0 12px rgba(0, 240, 255, 0.4); }
  button.op { color: #ff007f; border-color: rgba(255, 0, 127, 0.3); }
  button.op:hover { background: rgba(255, 0, 127, 0.25); color: #fff; box-shadow: 0 0 15px rgba(255, 0, 127, 0.5); }
  button.eq { background: #00f0ff; color: #020617; font-weight: 900; grid-column: span 2; }
  button.eq:hover { background: #38bdf8; box-shadow: 0 0 20px rgba(0, 240, 255, 0.8); }
</style>
</head>
<body>
  <div class="calc-box">
    <div class="display">
      <div class="sub" id="subDisp"></div>
      <div class="main" id="mainDisp">0</div>
    </div>
    <div class="grid">
      <button class="op" onclick="clearAll()">AC</button>
      <button class="op" onclick="del()">DEL</button>
      <button class="op" onclick="appendOp('%')">%</button>
      <button class="op" onclick="appendOp('/')">÷</button>
      <button onclick="appendNum('7')">7</button>
      <button onclick="appendNum('8')">8</button>
      <button onclick="appendNum('9')">9</button>
      <button class="op" onclick="appendOp('*')">×</button>
      <button onclick="appendNum('4')">4</button>
      <button onclick="appendNum('5')">5</button>
      <button onclick="appendNum('6')">6</button>
      <button class="op" onclick="appendOp('-')">−</button>
      <button onclick="appendNum('1')">1</button>
      <button onclick="appendNum('2')">2</button>
      <button onclick="appendNum('3')">3</button>
      <button class="op" onclick="appendOp('+')">+</button>
      <button onclick="appendNum('0')">0</button>
      <button onclick="appendNum('.')">.</button>
      <button class="eq" onclick="calculate()">=</button>
    </div>
  </div>
<script>
  let cur = '0';
  let expr = '';
  const mainDisp = document.getElementById('mainDisp');
  const subDisp = document.getElementById('subDisp');

  function appendNum(n) {
    if (cur === '0' && n !== '.') cur = n;
    else cur += n;
    mainDisp.textContent = cur;
  }

  function appendOp(op) {
    expr += cur + ' ' + op + ' ';
    subDisp.textContent = expr;
    cur = '0';
    mainDisp.textContent = cur;
  }

  function clearAll() {
    cur = '0';
    expr = '';
    mainDisp.textContent = cur;
    subDisp.textContent = '';
  }

  function del() {
    if (cur.length > 1) cur = cur.slice(0, -1);
    else cur = '0';
    mainDisp.textContent = cur;
  }

  function calculate() {
    try {
      const full = expr + cur;
      const res = Function('"use strict"; return (' + full + ')')();
      subDisp.textContent = full + ' =';
      cur = String(res);
      mainDisp.textContent = cur;
      expr = '';
    } catch {
      mainDisp.textContent = 'ERR';
      cur = '0';
    }
  }
</script>
</body>
</html>`
  }
};
