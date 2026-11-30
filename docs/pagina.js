// Completa la página con la versión publicada leyendo `version.json` (lo genera el script publicar-version, spec 024).
// La página funciona sin esto: si falta el archivo, está mal formado o no hay JavaScript, el botón ya trae el enlace directo al APK de la versión vigente
// (nunca un botón roto). Todo se escribe con textContent (nunca HTML) y el enlace solo se acepta si es https.
(function () {
  'use strict';

  function formatoTamano(bytes) {
    var b = Math.trunc(bytes);
    if (b >= 1073741824) return unDecimal(b / 1073741824) + ' GB';
    if (b >= 1048576) return unDecimal(b / 1048576) + ' MB';
    if (b >= 1024) return Math.floor(b / 1024) + ' KB';
    return b + ' B';
  }
  // Un decimal con coma, sin «,0», redondeo mitad hacia arriba (igual que la app y el panel).
  function unDecimal(x) {
    var partes = String(x).split('.');
    var frac = partes[1] || '';
    var decimas = Number(partes[0]) * 10 + Number((frac + '0').charAt(0));
    if (Number((frac + '00').charAt(1)) >= 5) decimas += 1;
    var entero = Math.floor(decimas / 10);
    var dec = decimas % 10;
    return dec === 0 ? String(entero) : entero + ',' + dec;
  }

  function valido(d) {
    return d && typeof d === 'object' &&
      Number.isInteger(d.versionCode) && d.versionCode > 0 &&
      typeof d.versionName === 'string' && d.versionName.length > 0 && d.versionName.length <= 30 &&
      typeof d.apkUrl === 'string' && /^https:\/\/[^ ]+$/.test(d.apkUrl) && d.apkUrl.length <= 500 &&
      typeof d.sha256 === 'string' && /^[0-9a-f]{64}$/.test(d.sha256) &&
      Number.isInteger(d.tamanoBytes) && d.tamanoBytes > 0;
  }

  // «25 de noviembre de 2026» en hora de Lima (si la fecha no es válida, simplemente no se muestra).
  function fechaLima(iso) {
    if (typeof iso !== 'string') return '';
    var f = new Date(iso);
    if (isNaN(f.getTime())) return '';
    try {
      return new Intl.DateTimeFormat('es-PE', { timeZone: 'America/Lima', day: 'numeric', month: 'long', year: 'numeric' }).format(f);
    } catch (e) { return ''; }
  }

  // «25 de noviembre de 2026» en hora de Lima (si la fecha no es válida, simplemente no se muestra).
  function fechaLima(iso) {
    if (typeof iso !== 'string') return '';
    var f = new Date(iso);
    if (isNaN(f.getTime())) return '';
    try {
      return new Intl.DateTimeFormat('es-PE', { timeZone: 'America/Lima', day: 'numeric', month: 'long', year: 'numeric' }).format(f);
    } catch (e) { return ''; }
  }

  // «25 de noviembre de 2026» en hora de Lima (si la fecha no es válida, simplemente no se muestra).
  function fechaLima(iso) {
    if (typeof iso !== 'string') return '';
    var f = new Date(iso);
    if (isNaN(f.getTime())) return '';
    try {
      return new Intl.DateTimeFormat('es-PE', { timeZone: 'America/Lima', day: 'numeric', month: 'long', year: 'numeric' }).format(f);
    } catch (e) { return ''; }
  }

  function aplicar(d) {
    var boton = document.getElementById('descarga');
    var detalle = document.getElementById('detalle-version');
    boton.href = d.apkUrl; // el botón sigue diciendo «Descargar»: solo cambia a dónde lleva (siempre https)
    var partes = ['Versión ' + d.versionName, formatoTamano(d.tamanoBytes)];
    var fecha = fechaLima(d.actualizadoEn);
    if (fecha) partes.push(fecha);
    detalle.textContent = partes.join(' · ');
    detalle.hidden = false;
    document.getElementById('huella-archivo').textContent = d.sha256;
    if (typeof d.huellaCertificado === 'string' && /^[0-9A-Fa-f:]{64,95}$/.test(d.huellaCertificado)) {
      document.getElementById('huella-llave').textContent = d.huellaCertificado;
      document.getElementById('bloque-llave').hidden = false;
    }
  }

  fetch('version.json', { cache: 'no-cache' })
    .then(function (r) { return r.ok ? r.json() : null; })
    .then(function (d) { if (valido(d)) aplicar(d); })
    .catch(function () { /* sin version.json: queda el enlace directo del HTML */ });
})();
