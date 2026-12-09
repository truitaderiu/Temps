import React, { useEffect, useRef } from 'react';

const MOON_VERT = `
attribute vec2 aPos;
void main() {
  gl_Position = vec4(aPos, 0.0, 1.0);
}
`;

const MOON_FRAG = `
precision highp float;

uniform sampler2D uMoonTex;
uniform vec2 uResolution;
uniform vec2 uTexSize;
uniform float uRadius;
uniform float uPhase;
uniform float uShowGlow;

float luma(vec3 c) {
  return dot(c, vec3(0.299, 0.587, 0.114));
}

void main() {
  vec2 fragCoord = vec2(gl_FragCoord.x, uResolution.y - gl_FragCoord.y);
  vec2 center = uResolution * 0.5;
  float radius = max(uRadius, 1.0);
  vec2 p = (fragCoord - center) / radius;
  float r = length(p);

  float phi = uPhase * 6.28318530718;
  vec3 L = vec3(sin(phi), 0.0, -cos(phi));
  float illuminationFrac = 0.5 * (1.0 - cos(phi));

  float aa = max(1.35 / radius, 0.008);
  float diskAlpha = 1.0 - smoothstep(1.0 - aa, 1.0 + aa, r);

  float glowAlpha = 0.0;
  vec3 glowColor = vec3(0.84, 0.90, 1.0);
  if (uShowGlow > 0.5) {
    float maxCanvasR = (0.5 * min(uResolution.x, uResolution.y)) / radius;
    float distOutside = max(r - 0.98, 0.0);
    vec2 dir2d = (r > 0.001) ? vec2(p.x / r, -p.y / r) : vec2(0.0);
    float limbBias = mix(0.68, 1.0, clamp(dot(dir2d, L.xy) * 0.5 + 0.5, 0.0, 1.0));
    float directionalWeight = mix(limbBias, 1.0, illuminationFrac);
    float softAura = exp(-distOutside * 6.2) * 0.30 + exp(-distOutside * 14.0) * 0.18;
    float edgeFade = 1.0 - smoothstep(max(1.02, maxCanvasR * 0.72), max(1.05, maxCanvasR - 0.01), r);
    glowAlpha = softAura * edgeFade * directionalWeight * (0.14 + 0.86 * illuminationFrac);
  }

  vec3 diskColor = vec3(0.0);
  if (diskAlpha > 0.001) {
    vec2 pSafe = (r > 0.9995) ? (p / r) * 0.9995 : p;
    float nz = sqrt(max(0.0, 1.0 - dot(pSafe, pSafe)));
    vec3 N = normalize(vec3(pSafe.x, -pSafe.y, nz));

    float lon = atan(N.x, N.z);
    float lat = asin(clamp(N.y, -1.0, 1.0));
    float u = clamp(0.5 + lon / 6.28318530718, 0.001, 0.999);
    float v = clamp(0.5 - lat / 3.14159265359, 0.001, 0.999);

    vec3 rawAlbedo = texture2D(uMoonTex, vec2(u, v)).rgb;
    float lum = luma(rawAlbedo);
    vec3 tinted = mix(vec3(lum), rawAlbedo, 0.78);
    vec3 albedo = clamp(pow(max(tinted, vec3(0.0001)), vec3(1.16)) * 1.18, 0.0, 1.0);

    vec2 stepUv = vec2(1.2) / max(uTexSize, vec2(1.0));
    float lRight = luma(texture2D(uMoonTex, clamp(vec2(u + stepUv.x, v), 0.001, 0.999)).rgb);
    float lLeft  = luma(texture2D(uMoonTex, clamp(vec2(u - stepUv.x, v), 0.001, 0.999)).rgb);
    float lDown  = luma(texture2D(uMoonTex, clamp(vec2(u, v + stepUv.y), 0.001, 0.999)).rgb);
    float lUp    = luma(texture2D(uMoonTex, clamp(vec2(u, v - stepUv.y), 0.001, 0.999)).rgb);

    float rawMu0 = dot(N, L);
    float terminatorZone = exp(-rawMu0 * rawMu0 * 14.0);
    vec3 bumpN = normalize(N + vec3((lLeft - lRight) * 0.42, (lDown - lUp) * 0.42, 0.0) * terminatorZone);

    float mu0 = dot(bumpN, L);
    float mu = max(N.z, 0.02);
    float sunMask = smoothstep(-0.065, 0.095, mu0);
    float posMu0 = max(mu0, 0.0);

    float lommelSeeliger = (posMu0 / max(posMu0 + mu, 0.001)) * 2.0;
    float softLambert = (posMu0 > 0.0001) ? pow(posMu0, 0.72) : 0.0;
    float sunlitIntensity = mix(lommelSeeliger, softLambert, 0.22) * sunMask;

    vec3 sunlit = albedo * vec3(1.03, 1.01, 0.96) * (sunlitIntensity * 1.16);
    float earthshineLevel = mix(0.115, 0.195, 1.0 - illuminationFrac);
    vec3 earthshine = albedo * vec3(0.62, 0.74, 0.95) * earthshineLevel * (0.72 + 0.28 * mu);

    float rimBase = max(1.0 - clamp(N.z, 0.0, 1.0), 0.0001);
    float rimMask = pow(rimBase, 2.8);
    vec3 darkRim = vec3(0.46, 0.58, 0.78) * rimMask * (0.14 * (1.0 - sunMask));
    vec3 litRim = vec3(0.95, 0.97, 1.0) * rimMask * sunMask * 0.08;

    diskColor = clamp(sunlit + earthshine * (1.0 - sunMask * 0.75) + darkRim + litRim, 0.0, 1.0);
  }

  vec3 outRgb = diskColor * diskAlpha + glowColor * glowAlpha * (1.0 - diskAlpha);
  float outAlpha = diskAlpha + glowAlpha * (1.0 - diskAlpha);
  gl_FragColor = vec4(clamp(outRgb, 0.0, 1.0), clamp(outAlpha, 0.0, 1.0));
}
`;

// Shared loaded NASA LRO Moon texture across all Moon instances
let sharedMoonImg: HTMLImageElement | null = null;
let sharedMoonPromise: Promise<HTMLImageElement> | null = null;

function loadMoonImage(): Promise<HTMLImageElement> {
  if (sharedMoonImg && sharedMoonImg.complete && sharedMoonImg.naturalWidth > 0) {
    return Promise.resolve(sharedMoonImg);
  }
  if (!sharedMoonPromise) {
    sharedMoonPromise = new Promise((resolve, reject) => {
      const img = new Image();
      img.onload = () => {
        if (img.naturalWidth > 0) {
          sharedMoonImg = img;
          resolve(img);
        } else {
          sharedMoonPromise = null;
          reject(new Error('Empty moon texture'));
        }
      };
      img.onerror = (err) => {
        sharedMoonPromise = null;
        reject(err);
      };
      img.src = new URL('./assets/moon_lro_texture.webp', document.baseURI).href;
    });
  }
  return sharedMoonPromise;
}

// Single shared offscreen WebGL renderer so mounting 35+ calendar moons never exhausts
// browser WebGL context limits (8-16 in Chromium/Helium & Firefox/Zen).
interface SharedWebGLMoon {
  canvas: HTMLCanvasElement;
  gl: WebGLRenderingContext;
  prog: WebGLProgram;
  tex: WebGLTexture;
  texUploaded: boolean;
  texW: number;
  texH: number;
  uMoonTex: WebGLUniformLocation | null;
  uResolution: WebGLUniformLocation | null;
  uTexSize: WebGLUniformLocation | null;
  uRadius: WebGLUniformLocation | null;
  uPhase: WebGLUniformLocation | null;
  uShowGlow: WebGLUniformLocation | null;
}

let sharedRenderer: SharedWebGLMoon | null = null;
let webglDisabled = false;

function getSharedMoonRenderer(): SharedWebGLMoon | null {
  if (webglDisabled) return null;
  if (sharedRenderer) {
    if (sharedRenderer.gl.isContextLost()) {
      sharedRenderer = null;
    } else {
      return sharedRenderer;
    }
  }

  const canvas = document.createElement('canvas');
  canvas.width = 256;
  canvas.height = 256;
  const gl = canvas.getContext('webgl', {
    alpha: true,
    premultipliedAlpha: true,
    antialias: true,
    preserveDrawingBuffer: true,
  });
  if (!gl) {
    webglDisabled = true;
    return null;
  }

  canvas.addEventListener('webglcontextlost', (e) => {
    e.preventDefault();
    sharedRenderer = null;
  });

  const compile = (type: number, src: string) => {
    const s = gl.createShader(type);
    if (!s) return null;
    gl.shaderSource(s, src);
    gl.compileShader(s);
    return gl.getShaderParameter(s, gl.COMPILE_STATUS) ? s : null;
  };

  const vs = compile(gl.VERTEX_SHADER, MOON_VERT);
  const fs = compile(gl.FRAGMENT_SHADER, MOON_FRAG);
  if (!vs || !fs) {
    webglDisabled = true;
    return null;
  }

  const prog = gl.createProgram();
  if (!prog) {
    webglDisabled = true;
    return null;
  }
  gl.attachShader(prog, vs);
  gl.attachShader(prog, fs);
  gl.linkProgram(prog);
  if (!gl.getProgramParameter(prog, gl.LINK_STATUS)) {
    webglDisabled = true;
    return null;
  }

  gl.useProgram(prog);
  const buf = gl.createBuffer();
  gl.bindBuffer(gl.ARRAY_BUFFER, buf);
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]), gl.STATIC_DRAW);
  const pos = gl.getAttribLocation(prog, 'aPos');
  gl.enableVertexAttribArray(pos);
  gl.vertexAttribPointer(pos, 2, gl.FLOAT, false, 0, 0);

  const tex = gl.createTexture();
  if (!tex) {
    webglDisabled = true;
    return null;
  }
  gl.activeTexture(gl.TEXTURE0);
  gl.bindTexture(gl.TEXTURE_2D, tex);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);

  sharedRenderer = {
    canvas,
    gl,
    prog,
    tex,
    texUploaded: false,
    texW: 512,
    texH: 256,
    uMoonTex: gl.getUniformLocation(prog, 'uMoonTex'),
    uResolution: gl.getUniformLocation(prog, 'uResolution'),
    uTexSize: gl.getUniformLocation(prog, 'uTexSize'),
    uRadius: gl.getUniformLocation(prog, 'uRadius'),
    uPhase: gl.getUniformLocation(prog, 'uPhase'),
    uShowGlow: gl.getUniformLocation(prog, 'uShowGlow'),
  };
  return sharedRenderer;
}

function drawFallback2d(
  ctx: CanvasRenderingContext2D,
  px: number,
  normPhase: number,
  showAtmosphericGlow: boolean,
) {
  ctx.clearRect(0, 0, px, px);
  const cx = px / 2;
  const cy = px / 2;
  const r = px * (showAtmosphericGlow ? 0.415 : 0.475);
  const illum = 0.5 * (1 - Math.cos(normPhase * 2 * Math.PI));

  if (illum > 0.05 && showAtmosphericGlow) {
    const g = ctx.createRadialGradient(cx, cy, r * 0.85, cx, cy, px * 0.5);
    g.addColorStop(0, `rgba(214,228,255,${0.26 * illum})`);
    g.addColorStop(1, 'rgba(214,228,255,0)');
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, px, px);
  }

  ctx.beginPath();
  ctx.arc(cx, cy, r, 0, Math.PI * 2);
  ctx.fillStyle = '#1D2940';
  ctx.fill();

  ctx.save();
  ctx.beginPath();
  ctx.arc(cx, cy, r, 0, Math.PI * 2);
  ctx.clip();
  const waxing = normPhase < 0.5;
  ctx.fillStyle = '#E6E7E2';
  ctx.beginPath();
  ctx.arc(cx, cy, r, waxing ? -Math.PI / 2 : Math.PI / 2, waxing ? Math.PI / 2 : (3 * Math.PI) / 2);
  const k = Math.cos(normPhase * 2 * Math.PI);
  ctx.ellipse(
    cx,
    cy,
    Math.abs(k) * r,
    r,
    0,
    waxing ? Math.PI / 2 : -Math.PI / 2,
    waxing ? -Math.PI / 2 : Math.PI / 2,
    (waxing && k > 0) || (!waxing && k < 0),
  );
  ctx.fill();
  ctx.restore();
}

function renderMoonTo2dCanvas(
  target: HTMLCanvasElement,
  px: number,
  normPhase: number,
  showAtmosphericGlow: boolean,
  img: HTMLImageElement | null,
) {
  const ctx2d = target.getContext('2d');
  if (!ctx2d) return;

  if (!img) {
    drawFallback2d(ctx2d, px, normPhase, showAtmosphericGlow);
    return;
  }

  const renderer = getSharedMoonRenderer();
  if (!renderer) {
    drawFallback2d(ctx2d, px, normPhase, showAtmosphericGlow);
    return;
  }

  try {
    const { gl, canvas: off, prog } = renderer;
    if (off.width !== px || off.height !== px) {
      off.width = px;
      off.height = px;
    }

    gl.useProgram(prog);
    gl.activeTexture(gl.TEXTURE0);
    gl.bindTexture(gl.TEXTURE_2D, renderer.tex);

    if (!renderer.texUploaded) {
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, img);
      renderer.texUploaded = true;
      renderer.texW = img.naturalWidth || 512;
      renderer.texH = img.naturalHeight || 256;
    }

    gl.viewport(0, 0, px, px);
    gl.clearColor(0, 0, 0, 0);
    gl.clear(gl.COLOR_BUFFER_BIT);

    gl.uniform1i(renderer.uMoonTex, 0);
    gl.uniform2f(renderer.uResolution, px, px);
    gl.uniform2f(renderer.uTexSize, renderer.texW, renderer.texH);
    gl.uniform1f(renderer.uRadius, px * (showAtmosphericGlow ? 0.415 : 0.475));
    gl.uniform1f(renderer.uPhase, normPhase);
    gl.uniform1f(renderer.uShowGlow, showAtmosphericGlow ? 1.0 : 0.0);

    gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);

    ctx2d.clearRect(0, 0, px, px);
    ctx2d.drawImage(off, 0, 0, px, px);
  } catch {
    drawFallback2d(ctx2d, px, normPhase, showAtmosphericGlow);
  }
}

export const RealisticMoonView: React.FC<{
  phaseFraction: number;
  size?: number;
  showAtmosphericGlow?: boolean;
}> = ({ phaseFraction, size = 104, showAtmosphericGlow = true }) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const normPhase = (((Number.isFinite(phaseFraction) ? phaseFraction : 0.5) % 1) + 1) % 1;

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    let cancelled = false;

    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const px = Math.max(16, Math.round(size * dpr));
    if (canvas.width !== px || canvas.height !== px) {
      canvas.width = px;
      canvas.height = px;
    }

    // Immediate crisp 2D draw while texture loads so it's never blank/white
    if (sharedMoonImg && sharedMoonImg.complete && sharedMoonImg.naturalWidth > 0) {
      renderMoonTo2dCanvas(canvas, px, normPhase, showAtmosphericGlow, sharedMoonImg);
    } else {
      renderMoonTo2dCanvas(canvas, px, normPhase, showAtmosphericGlow, null);
      loadMoonImage()
        .then((img) => {
          if (!cancelled) {
            renderMoonTo2dCanvas(canvas, px, normPhase, showAtmosphericGlow, img);
          }
        })
        .catch(() => {
          // 2D fallback already painted
        });
    }

    return () => {
      cancelled = true;
    };
  }, [normPhase, size, showAtmosphericGlow]);

  return (
    <canvas
      ref={canvasRef}
      style={{
        width: size,
        height: size,
        minWidth: size,
        minHeight: size,
        display: 'block',
        flexShrink: 0,
      }}
    />
  );
};
