'use strict';
/* FrameNote · cliente web (sin dependencias).
   Las reglas de negocio viven en los servicios; aquí solo se reflejan para guiar a la persona
   y el servidor las vuelve a validar siempre. */

const root = document.querySelector('#app');
let token = sessionStorage.getItem('framenoteToken');
let config = {googleClientId:'',paymentsProvider:'simulated',paypalMode:''};
let me = null;
let spaces = [];
let unread = 0;
let revision = 0;
let canLeavePage = () => true;
let activeRoute = location.hash || '#/';
let navigationGeneration = 0;
let refreshing = null;
let shell = null;

/* ---------- Vocabulario ---------- */
const labels = {DRAFT:'Borrador',EDITING:'En edición',IN_REVIEW:'En revisión',CHANGES_REQUESTED:'Cambios solicitados',APPROVED:'Aprobado',ARCHIVED:'Archivado',PENDING:'Pendiente',IN_PROGRESS:'En curso',RESOLVED:'Resuelta',REOPENED:'Reabierta',OWNER:'Propietario',EDITOR:'Editor',REVIEWER:'Revisor',MEMBER:'Integrante',FREE:'Free',PRO:'Pro',STUDIO:'Studio',CREATED:'Iniciado',CAPTURED:'Pago recibido',COMPLETED:'Pagado',FAILED:'Fallido',CANCELLED:'Cancelado',AVAILABLE:'Disponible',DELETED:'Eliminado'};
const label = value => labels[value] || value;
const flow = ['DRAFT','EDITING','IN_REVIEW','APPROVED','ARCHIVED'];
// Mismas reglas que BusinessRules.projectTransitions en el backend (el servidor vuelve a validarlas).
const projectTransitions = [
  ['DRAFT','EDITING',['OWNER','EDITOR'],'Empezar edición'],
  ['CHANGES_REQUESTED','EDITING',['OWNER','EDITOR'],'Retomar edición'],
  ['EDITING','IN_REVIEW',['OWNER','EDITOR'],'Enviar a revisión'],
  ['IN_REVIEW','CHANGES_REQUESTED',['OWNER','REVIEWER'],'Solicitar cambios'],
  ['IN_REVIEW','APPROVED',['OWNER','REVIEWER'],'Aprobar'],
  ['APPROVED','ARCHIVED',['OWNER'],'Archivar'],
  ['APPROVED','EDITING',['OWNER'],'Reabrir edición'],
  ['ARCHIVED','APPROVED',['OWNER'],'Desarchivar']
];
const noteStates = {PENDING:['IN_PROGRESS','RESOLVED'],IN_PROGRESS:['RESOLVED'],RESOLVED:['REOPENED'],REOPENED:['IN_PROGRESS','RESOLVED']};
const noteActions = {IN_PROGRESS:'Marcar en curso',RESOLVED:'Resolver',REOPENED:'Reabrir'};
const readOnly = status => ['APPROVED','ARCHIVED'].includes(status);

/* ---------- Formato ---------- */
const megabytes = bytes => {
  const mb = bytes / 1048576;
  return mb >= 1024 ? (mb / 1024).toFixed(mb >= 10240 ? 0 : 1) + ' GB' : mb.toFixed(mb < 10 ? 1 : 0) + ' MB';
};
const dateText = value => value ? new Date(value).toLocaleString('es-EC',{dateStyle:'medium',timeStyle:'short'}) : '';
const dayText = value => value ? new Date(value + 'T12:00:00').toLocaleDateString('es-EC',{day:'numeric',month:'short',year:'numeric'}) : '';
function relative(value) {
  const seconds = (Date.now() - new Date(value).getTime()) / 1000;
  const format = new Intl.RelativeTimeFormat('es',{numeric:'auto'});
  for (const [limit,unit,size] of [[60,'second',1],[3600,'minute',60],[86400,'hour',3600],[604800,'day',86400]])
    if (Math.abs(seconds) < limit) return format.format(-Math.round(seconds / size),unit);
  return new Date(value).toLocaleDateString('es-EC',{day:'numeric',month:'short'});
}
const today = () => new Date().toISOString().slice(0,10);
function daysUntil(date) {
  return Math.round((new Date(date + 'T00:00:00Z') - new Date(today() + 'T00:00:00Z')) / 86400000);
}
const clock = ms => {
  const value = Math.max(0,Math.floor(ms));
  return String(Math.floor(value / 60000)).padStart(2,'0') + ':' + String(Math.floor(value / 1000) % 60).padStart(2,'0') +
    '.' + String(value % 1000).padStart(3,'0');
};
const shortClock = ms => String(Math.floor(ms / 60000)).padStart(2,'0') + ':' + String(Math.floor(ms / 1000) % 60).padStart(2,'0');
const plural = (n, one, many) => n + ' ' + (n === 1 ? one : many);

/* ---------- Construcción del DOM ---------- */
const icons = {
  logo:'<path d="M4 5h16v14H4z" fill="none"/><path d="M4 9h16M8 5v4M12 5v4M16 5v4"/><path d="m10 13 4 2-4 2z" fill="currentColor"/>',
  home:'<path d="M3 11 12 4l9 7"/><path d="M5 10v10h14V10"/><path d="M10 20v-6h4v6"/>',
  folder:'<path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/>',
  bell:'<path d="M6 8a6 6 0 1 1 12 0c0 7 3 8 3 8H3s3-1 3-8"/><path d="M10 20a2 2 0 0 0 4 0"/>',
  card:'<rect x="3" y="5" width="18" height="14" rx="2"/><path d="M3 10h18M7 15h4"/>',
  user:'<circle cx="12" cy="8" r="4"/><path d="M4 21a8 8 0 0 1 16 0"/>',
  logout:'<path d="M15 4h3a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-3"/><path d="M10 17l-5-5 5-5M5 12h11"/>',
  plus:'<path d="M12 5v14M5 12h14"/>',
  search:'<circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/>',
  chevron:'<path d="m9 6 6 6-6 6"/>',
  back:'<path d="m15 6-6 6 6 6"/>',
  film:'<rect x="3" y="4" width="18" height="16" rx="2"/><path d="M7 4v16M17 4v16M3 9h4M3 15h4M17 9h4M17 15h4"/>',
  play:'<path d="M7 4v16l13-8z" fill="currentColor" stroke="none"/>',
  pause:'<path d="M7 4h4v16H7zM13 4h4v16h-4z" fill="currentColor" stroke="none"/>',
  upload:'<path d="M12 16V4M7 9l5-5 5 5"/><path d="M4 16v3a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-3"/>',
  users:'<circle cx="9" cy="8" r="3.5"/><path d="M2.5 20a6.5 6.5 0 0 1 13 0"/><path d="M16 4.5a3.5 3.5 0 0 1 0 7M18 14a6 6 0 0 1 3.5 6"/>',
  activity:'<path d="M3 12h4l3-8 4 16 3-8h4"/>',
  settings:'<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"/>',
  calendar:'<rect x="3" y="5" width="18" height="16" rx="2"/><path d="M3 10h18M8 3v4M16 3v4"/>',
  check:'<path d="m5 12 5 5L20 7"/>',
  x:'<path d="M6 6l12 12M18 6 6 18"/>',
  alert:'<path d="M12 3 2 20h20z"/><path d="M12 10v4M12 17h.01"/>',
  info:'<circle cx="12" cy="12" r="9"/><path d="M12 11v5M12 8h.01"/>',
  trash:'<path d="M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3"/>',
  edit:'<path d="M4 20h4L19 9l-4-4L4 16z"/><path d="m13 7 4 4"/>',
  pen:'<path d="M3 21c3-1 5-3 7-6l7-7a2.8 2.8 0 0 0-4-4l-7 7c-3 2-5 4-6 7"/>',
  line:'<path d="M5 19 19 5"/>',
  undo:'<path d="M9 14 4 9l5-5"/><path d="M4 9h11a5 5 0 0 1 0 10h-3"/>',
  message:'<path d="M4 5h16v11H8l-4 4z"/>',
  flag:'<path d="M5 21V4M5 4h11l-2 4 2 4H5"/>',
  clock:'<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
  layers:'<path d="m12 3 9 5-9 5-9-5z"/><path d="m3 13 9 5 9-5"/>',
  send:'<path d="M4 12 20 4l-6 16-3-7z"/>',
  mail:'<rect x="3" y="5" width="18" height="14" rx="2"/><path d="m3 7 9 6 9-6"/>',
  star:'<path d="m12 3 2.8 5.8 6.2.9-4.5 4.4 1 6.2L12 17.4l-5.5 2.9 1-6.2L3 9.7l6.2-.9z"/>',
  menu:'<path d="M4 6h16M4 12h16M4 18h16"/>',
  refresh:'<path d="M20 11a8 8 0 0 0-14.8-3.6L4 9"/><path d="M4 4v5h5M4 13a8 8 0 0 0 14.8 3.6L20 15"/><path d="M20 20v-5h-5"/>',
  hd:'<rect x="3" y="5" width="18" height="14" rx="2"/><path d="M7 9v6M7 12h3M10 9v6M14 9v6h2a2 2 0 0 0 2-2v-2a2 2 0 0 0-2-2z"/>'
};
function icon(name) {
  const svg = document.createElementNS('http://www.w3.org/2000/svg','svg');
  svg.setAttribute('viewBox','0 0 24 24');
  svg.setAttribute('fill','none');
  svg.setAttribute('stroke','currentColor');
  svg.setAttribute('stroke-width','1.8');
  svg.setAttribute('stroke-linecap','round');
  svg.setAttribute('stroke-linejoin','round');
  svg.setAttribute('aria-hidden','true');
  svg.innerHTML = icons[name] || '';
  return svg;
}
/** h('div.card.pad', {onclick}, hijos…): crea un elemento con clases, atributos e hijos. */
function h(spec, attrs, ...children) {
  if (attrs == null || typeof attrs !== 'object' || attrs instanceof Node || Array.isArray(attrs)) {
    children.unshift(attrs);
    attrs = {};
  }
  const [tag,...classes] = spec.split('.');
  const element = document.createElement(tag || 'div');
  if (classes.length) element.className = classes.join(' ');
  for (const [key,value] of Object.entries(attrs)) {
    if (value == null || value === false) continue;
    if (key.startsWith('on')) element[key] = value;
    else if (key === 'class') element.className += (element.className ? ' ' : '') + value;
    else if (key in element && !key.includes('-') && key !== 'list') element[key] = value;
    else element.setAttribute(key,value === true ? '' : value);
  }
  append(element,children);
  return element;
}
/** Reemplaza el contenido ignorando los valores vacíos (null/false), a diferencia de replaceChildren. */
function fill(parent, ...children) {
  parent.replaceChildren();
  return append(parent,children);
}
function append(parent, children) {
  for (const child of children.flat(Infinity)) {
    if (child == null || child === false) continue;
    parent.append(child instanceof Node ? child : document.createTextNode(String(child)));
  }
  return parent;
}
/** Botón que ejecuta una acción asíncrona, se deshabilita mientras corre y muestra el error. */
function btn(text, action, {variant = '', iconName, size = '', title, disabled} = {}) {
  const control = h('button.btn',{type:'button',title,disabled,'aria-label':text ? null : title});
  if (variant) control.classList.add(...variant.split(' '));
  if (size) control.classList.add(size);
  if (!text) control.classList.add('icon');
  if (iconName) control.append(icon(iconName));
  if (text) control.append(text);
  if (action) control.onclick = event => run(control,() => action(event));
  return control;
}
async function run(control, action) {
  if (control?.disabled) return;
  if (control) { control.disabled = true; control.classList.add('busy'); }
  try { await action(); }
  catch (error) { toast(error.message,'error'); }
  finally { if (control) { control.disabled = false; control.classList.remove('busy'); } }
}
function field(labelText, control, hint) {
  return h('label.field',h('span',labelText),control,hint && h('small',hint));
}
function textInput(name, attrs = {}) { return h('input',{name,type:'text',...attrs}); }
function select(name, options, value) {
  const element = h('select',{name});
  for (const [optionValue,text] of options) element.append(h('option',{value:optionValue,selected:optionValue === value},text));
  return element;
}
/** Formulario con botón de envío: los errores del servidor se muestran como aviso. */
function formOf(children, submitText, onSubmit, {variant = 'primary', iconName, cancel} = {}) {
  const submit = btn(submitText,null,{variant,iconName});
  submit.type = 'submit';
  const actions = h('div.form-actions',cancel,submit);
  const element = h('form.form',{novalidate:false},children,actions);
  element.onsubmit = event => {
    event.preventDefault();
    run(submit,() => onSubmit(new FormData(element),element));
  };
  return element;
}
function badge(status, extra) { return h('span.badge.' + status,{class:extra},label(status)); }
function roleBadge(role) { return h('span.badge.role',label(role)); }
const avatarColors = ['#7c6cf2','#e0607e','#2fae86','#e39a2d','#3d8fe0','#b35fd8','#d0574a','#2a9bb0'];
function avatar(name = '?', size = '') {
  const initials = name.trim().split(/\s+/).slice(0,2).map(part => part[0]).join('').toUpperCase() || '?';
  let hash = 0;
  for (const char of name) hash = (hash * 31 + char.charCodeAt(0)) >>> 0;
  const element = h('span.avatar',{class:size,title:name},initials);
  element.style.background = avatarColors[hash % avatarColors.length];
  return element;
}
const gradients = [['#4b3fbf','#1d3f6e'],['#7a2f62','#2a2457'],['#1f5d55','#1b2c4a'],['#6a4a1c','#3a1f45'],['#294a8a','#1f6b6b'],['#5a2a7a','#7a3a3a']];
function thumb(seed, iconName = 'film') {
  let hash = 0;
  for (const char of seed) hash = (hash * 33 + char.charCodeAt(0)) >>> 0;
  const [a,b] = gradients[hash % gradients.length];
  const element = h('div.thumb',icon(iconName));
  element.style.background = 'linear-gradient(135deg,' + a + ',' + b + ')';
  return element;
}
function empty(iconName, title, text, action) {
  return h('div.empty',h('div.icon-tile',icon(iconName)),h('h3',title),text && h('p',text),action);
}
function banner(text, kind = '', iconName = 'info') { return h('div.banner',{class:kind},icon(iconName),h('div',text)); }
function progressBar(percent, kind = '') {
  const bar = h('div.progress',{class:kind,role:'progressbar','aria-valuenow':Math.round(percent),'aria-valuemin':0,'aria-valuemax':100});
  const fill = h('span');
  fill.style.width = Math.max(0,Math.min(100,percent)) + '%';
  bar.append(fill);
  return bar;
}
function dueChip(project, overdue) {
  if (!project.dueDate) return null;
  const days = daysUntil(project.dueDate);
  const done = readOnly(project.status);
  const late = overdue ?? (days < 0 && !done);
  const soon = !late && !done && days <= 3;
  const text = late ? 'Venció ' + dayText(project.dueDate) : days === 0 && !done ? 'Entrega hoy' :
    days === 1 && !done ? 'Entrega mañana' : 'Entrega ' + dayText(project.dueDate);
  return h('span.due',{class:late ? 'late' : soon ? 'soon' : ''},icon('calendar'),text);
}

/* ---------- Avisos y diálogos ---------- */
function toast(message, kind = 'success') {
  if (!message) return;
  let holder = document.querySelector('.toasts');
  if (!holder) holder = append(document.body,[h('div.toasts',{'aria-live':'polite',role:'status'})]).lastChild;
  const close = h('button',{type:'button','aria-label':'Cerrar'},icon('x'));
  const element = h('div.toast',{class:kind},icon(kind === 'error' ? 'alert' : kind === 'info' ? 'info' : 'check'),h('p',message),close);
  close.onclick = () => element.remove();
  holder.append(element);
  setTimeout(() => element.remove(),kind === 'error' ? 7000 : 4500);
}
function dialog(build) {
  return new Promise(resolve => {
    const element = h('dialog');
    const finish = value => { element.close(); element.remove(); resolve(value); };
    element.addEventListener('cancel',event => { event.preventDefault(); finish(null); });
    element.addEventListener('click',event => { if (event.target === element) finish(null); });
    append(element,[build(finish)]);
    document.body.append(element);
    element.showModal();
    element.querySelector('[autofocus],input,textarea,select')?.focus();
  });
}
function confirmDialog({title, message, confirmText = 'Confirmar', danger = false}) {
  return dialog(finish => h('div',
    h('div.modal-head',h('div',h('h2',title),message && h('p',message))),
    h('div.modal-foot',btn('Cancelar',() => finish(false),{variant:'ghost'}),
      btn(confirmText,() => finish(true),{variant:danger ? 'danger' : 'primary',iconName:danger ? 'trash' : null}))));
}
/** Ventana con formulario; onSubmit puede lanzar un error y la ventana queda abierta. */
function formDialog({title, description, fields, submitText, onSubmit}) {
  return dialog(finish => h('div',
    h('div.modal-head',h('div',h('h2',title),description && h('p',description)),
      btn('',() => finish(null),{variant:'ghost',iconName:'x',size:'sm',title:'Cerrar'})),
    h('div.modal-body',formOf(fields,submitText,async values => finish(await onSubmit(values) ?? true),
      {cancel:btn('Cancelar',() => finish(null),{variant:'ghost'})}))));
}

/* ---------- Sesión y API ---------- */
function setToken(value) {
  token = value || null;
  if (token) sessionStorage.setItem('framenoteToken',token);
  else sessionStorage.removeItem('framenoteToken');
}
function currentAccount() {
  try { return JSON.parse(atob(token.split('.')[1].replace(/-/g,'+').replace(/_/g,'/'))).sub; } catch { return null; }
}
/** Renueva el JWT con la cookie HttpOnly de sesión. Varias peticiones simultáneas comparten el intento. */
function refreshSession() {
  if (!refreshing) {
    const attempt = () => fetch('/api/auth/refresh',{method:'POST',credentials:'same-origin'});
    refreshing = attempt()
      .then(async response => {
        // Otra pestaña pudo rotar la cookie al mismo tiempo: se reintenta una vez.
        if (response.status === 401) { await new Promise(done => setTimeout(done,800)); response = await attempt(); }
        if (!response.ok) throw Error('Sin sesión');
        setToken((await response.json()).token);
        return true;
      })
      .catch(() => { setToken(null); return false; })
      .finally(() => { refreshing = null; });
  }
  return refreshing;
}
async function api(path, method = 'GET', body, retried = false) {
  const headers = {};
  if (token) headers.Authorization = 'Bearer ' + token;
  let payload = body;
  if (body && !(body instanceof FormData)) {
    headers['Content-Type'] = 'application/json';
    payload = JSON.stringify(body);
  }
  const response = await fetch('/api' + path,{method,headers,body:payload,credentials:'same-origin'});
  if (response.status === 401 && !path.startsWith('/auth/')) {
    if (!retried && await refreshSession()) return api(path,method,body,true);
    setToken(null);
    await navigate('/login',true);
    throw Error('Tu sesión terminó. Inicia sesión de nuevo.');
  }
  if (!response.ok) {
    const data = await response.json().catch(() => ({}));
    throw Error(data.error || data.message || 'La solicitud falló (' + response.status + ').');
  }
  return response.json();
}
/** Subida con barra de progreso (fetch no informa el avance del envío). */
function upload(path, formData, onProgress, retried = false) {
  return new Promise((resolve,reject) => {
    const request = new XMLHttpRequest();
    request.open('POST','/api' + path);
    if (token) request.setRequestHeader('Authorization','Bearer ' + token);
    request.upload.onprogress = event => { if (event.lengthComputable) onProgress(event.loaded / event.total); };
    request.onload = async () => {
      if (request.status === 401 && !retried && await refreshSession()) {
        upload(path,formData,onProgress,true).then(resolve,reject);
        return;
      }
      let data = {};
      try { data = JSON.parse(request.responseText); } catch {}
      if (request.status >= 200 && request.status < 300) resolve(data);
      else reject(Error(data.error || 'La subida falló (' + request.status + ').'));
    };
    request.onerror = () => reject(Error('Se perdió la conexión durante la subida.'));
    request.send(formData);
  });
}
async function signOut() {
  await fetch('/api/auth/logout',{method:'POST',credentials:'same-origin'}).catch(() => {});
  setToken(null);
  me = null;
  if (window.google?.accounts?.id) google.accounts.id.disableAutoSelect();
  await navigate('/login',true);
}
function pendingInvitation() { return sessionStorage.getItem('framenoteInvite') || undefined; }
/** Tras iniciar sesión: guarda el token y, si venía de una invitación, abre el proyecto. */
async function completeLogin(result) {
  setToken(result.token);
  sessionStorage.removeItem('framenoteInvite');
  if (result.invitationError) toast('Sesión iniciada, pero la invitación no pudo aceptarse: ' + result.invitationError,'error');
  if (result.projectId) { await navigate('/projects/' + result.projectId,true); toast('Te uniste al proyecto.'); }
  else await navigate('/',true);
}

/* ---------- Estructura de la aplicación ---------- */
function resetPage() {
  canLeavePage = () => true;
  revision++;
  document.querySelectorAll('dialog').forEach(element => element.remove());
}
function publicLayout() {
  shell = null;
  root.className = 'app public';
  root.replaceChildren();
  return root;
}
function navItem(iconName, text, path, extra) {
  const current = (location.hash.slice(1).split('?')[0] || '/');
  const active = path === '/' ? current === '/' : current === path || current.startsWith(path + '/');
  return h('button.nav-item',{type:'button',class:active ? 'active' : '',onclick:() => navigate(path)},icon(iconName),text,extra);
}
/** Barra lateral, barra superior y contenido. Se reconstruye en cada pantalla (es barato y evita estados viejos). */
function appLayout(crumbs = [], wide = false) {
  root.className = 'app';
  const count = unread ? h('span.count',unread > 99 ? '99+' : String(unread)) : null;
  const ownSpaces = spaces.filter(space => space.role === 'OWNER');
  const sidebar = h('aside.sidebar',
    h('div.brand',h('span.brand-mark',icon('logo')),h('span','Frame',h('b','Note'))),
    navItem('home','Panel','/'),
    navItem('bell','Notificaciones','/notifications',count),
    h('div.nav-label','Espacios'),
    spaces.map(space => navItem('folder',space.name,'/spaces/' + space.id)),
    h('div.nav-label','Cuenta'),
    ownSpaces.length ? navItem('card','Plan y facturación','/billing') : null,
    navItem('user','Mi perfil','/profile'),
    h('div.sidebar-foot',
      me && h('button.me',{type:'button',onclick:() => navigate('/profile')},avatar(me.name),h('div',h('strong',me.name),h('small',me.email))),
      h('button.nav-item',{type:'button',onclick:() => run(null,signOut)},icon('logout'),'Cerrar sesión')));
  const toggle = btn('',() => root.classList.toggle('menu-open'),{variant:'ghost menu-toggle',iconName:'menu',title:'Menú'});
  const trail = h('nav.crumbs',{'aria-label':'Ruta de navegación'});
  crumbs.forEach((entry,index) => {
    if (index) trail.append(icon('chevron'));
    trail.append(index === crumbs.length - 1 ? h('strong',entry.name) : h('button',{type:'button',onclick:() => navigate(entry.path)},entry.name));
  });
  const content = h('div.content',{class:wide ? 'wide' : ''});
  const main = h('main.main',h('header.topbar',toggle,trail),content);
  fill(root,sidebar,main);
  sidebar.addEventListener('click',event => { if (event.target.closest('.nav-item,.me')) root.classList.remove('menu-open'); });
  shell = {content};
  return content;
}
function loading(content) {
  fill(content,h('div.loading',h('div.skeleton',{style:'height:34px;width:40%'}),
    h('div.stats',[1,2,3,4].map(() => h('div.skeleton',{style:'height:76px'}))),
    h('div.skeleton',{style:'height:220px'})));
}
function pageHead({eyebrow, title, text, meta, actions}) {
  return h('div.page-head',
    h('div',eyebrow && h('div.eyebrow',eyebrow),h('h1',title),text && h('p',text),meta && h('div.meta',meta)),
    actions && h('div.actions',actions));
}
async function refreshUnread() {
  if (!token) return;
  try {
    const {count} = await api('/notifications/unread-count');
    if (count === unread) return;
    unread = count;
    const holder = [...document.querySelectorAll('.nav-item')].find(item => item.textContent.startsWith('Notificaciones'));
    if (holder) {
      holder.querySelector('.count')?.remove();
      if (count) holder.append(h('span.count',count > 99 ? '99+' : String(count)));
    }
  } catch {}
}
setInterval(refreshUnread,45000);

/* ---------- Acceso ---------- */
let googleScript;
function loadGoogle() {
  if (!googleScript) googleScript = new Promise((resolve,reject) => {
    const script = document.createElement('script');
    script.src = 'https://accounts.google.com/gsi/client';
    script.async = true;
    script.onload = resolve;
    script.onerror = () => reject(Error('No se pudo cargar el acceso con Google.'));
    document.head.append(script);
  });
  return googleScript;
}
function googleButton() {
  if (!config.googleClientId) return null;
  const holder = h('div.google-button');
  const wrapper = h('div.stack',{style:'gap:16px'},holder,h('div.divider','o con tu correo'));
  loadGoogle().then(() => {
    google.accounts.id.initialize({
      client_id: config.googleClientId,
      callback: response => run(null,async () => {
        await completeLogin(await api('/auth/google','POST',{credential:response.credential,invitation:pendingInvitation()}));
      })
    });
    google.accounts.id.renderButton(holder,{theme:'filled_black',size:'large',text:'continue_with',shape:'pill',locale:'es',width:340});
  }).catch(error => { holder.textContent = error.message; });
  return wrapper;
}
function authArt() {
  const feature = (iconName, title, text) => h('div.feature',h('div.icon-tile',icon(iconName)),h('div',h('strong',title),h('p',text)));
  const bar = h('div.bar');
  for (const left of [18,44,71]) { const mark = h('b'); mark.style.left = left + '%'; bar.append(mark); }
  return h('section.auth-art',
    h('div.brand',h('span.brand-mark',icon('logo')),h('span','Frame',h('b','Note'))),
    h('div',
      h('h2','Revisa video ',h('em','cuadro por cuadro'),' con tu equipo y tus clientes.'),
      h('p.lead','Observaciones con dibujo sobre el fotograma, versiones con notas de cambio y aprobación con un flujo claro.')),
    h('div.mock',h('div.screen',h('i')),bar),
    h('div.features',
      feature('flag','Observaciones en el instante exacto','Cada nota queda anclada al milisegundo y se puede dibujar encima.'),
      feature('layers','Versiones con historial','Compara qué cambió entre una entrega y la siguiente.'),
      feature('check','Aprobación sin pendientes','Un proyecto solo se aprueba cuando todo quedó resuelto.')));
}
function authView(mode = 'login', query = new URLSearchParams()) {
  const layout = publicLayout();
  const card = h('div.auth-card');
  layout.append(h('div.auth',authArt(),h('section.auth-panel',card)));
  const heading = (title, text) => h('div',h('h1',title),text && h('p',{style:'margin-top:6px'},text));
  if (pendingInvitation() && ['login','register'].includes(mode))
    card.append(banner('Te invitaron a un proyecto. Inicia sesión o crea tu cuenta para unirte.','','mail'));
  if (mode === 'forgot') {
    const email = h('input',{name:'email',type:'email',required:true,autocomplete:'email',placeholder:'tu@correo.com'});
    card.append(heading('Recupera tu contraseña','Te enviaremos un enlace para crear una contraseña nueva.'),
      formOf([field('Correo',email)],'Enviar enlace',async (values,element) => {
        const result = await api('/auth/password/forgot','POST',Object.fromEntries(values));
        element.reset();
        toast(result.message,'info');
      },{iconName:'send'}),
      h('div.auth-links',h('button.link',{type:'button',onclick:() => navigate('/login')},'← Volver a iniciar sesión')));
    return;
  }
  if (mode === 'reset') {
    const resetToken = query.get('token');
    if (!resetToken) {
      card.append(heading('Enlace no válido','Solicita un enlace nuevo para recuperar tu contraseña.'),
        btn('Solicitar otro enlace',() => navigate('/forgot'),{variant:'primary block'}));
      return;
    }
    const attrs = {type:'password',required:true,minLength:10,autocomplete:'new-password'};
    card.append(heading('Nueva contraseña','Usa al menos 10 caracteres.'),
      formOf([field('Contraseña nueva',h('input',{name:'password',...attrs})),field('Repite la contraseña',h('input',{name:'confirm',...attrs}))],
        'Guardar contraseña',async values => {
          if (values.get('password') !== values.get('confirm')) throw Error('Las contraseñas no coinciden.');
          const result = await api('/auth/password/reset','POST',{token:resetToken,password:values.get('password')});
          await navigate('/login',true);
          toast(result.message);
        }));
    return;
  }
  const register = mode === 'register';
  const fields = [];
  if (register) fields.push(field('Nombre',textInput('name',{required:true,autocomplete:'name',maxLength:120,placeholder:'Tu nombre'})));
  fields.push(field('Correo',h('input',{name:'email',type:'email',required:true,autocomplete:'email',placeholder:'tu@correo.com'})));
  fields.push(field('Contraseña',h('input',{name:'password',type:'password',required:true,
    ...(register ? {minLength:10,autocomplete:'new-password'} : {autocomplete:'current-password'})}),register ? 'Mínimo 10 caracteres.' : null));
  const submit = formOf(fields,register ? 'Crear cuenta' : 'Entrar',async values => {
    const body = Object.fromEntries(values);
    body.invitation = pendingInvitation();
    await completeLogin(await api('/auth/' + (register ? 'register' : 'login'),'POST',body));
  });
  submit.querySelector('.form-actions').style.justifyContent = 'stretch';
  submit.querySelector('button[type=submit]').classList.add('block');
  append(card,[
    heading(register ? 'Crea tu cuenta' : 'Bienvenido de nuevo',register ? 'Empieza gratis. Sin tarjeta.' : 'Entra para continuar con tus revisiones.'),
    googleButton(),
    submit,
    h('div.auth-links',
      h('span',register ? '¿Ya tienes cuenta? ' : '¿Nuevo en FrameNote? ',
        h('button.link',{type:'button',onclick:() => navigate(register ? '/login' : '/register')},register ? 'Inicia sesión' : 'Crea una cuenta')),
      !register && h('button.link',{type:'button',onclick:() => navigate('/forgot')},'¿Olvidaste tu contraseña?'))]);
}

/* ---------- Panel principal ---------- */
function projectCard(card) {
  const project = card.project;
  return h('button.project-card',{type:'button',onclick:() => navigate('/projects/' + project.id)},
    thumb(project.id),
    h('div.top',h('div',h('h3',project.name),h('div.client',project.client || card.workspaceName)),badge(project.status)),
    project.description && h('p.desc',project.description),
    h('div.foot',dueChip(project,card.overdue) || h('span','Creado ' + relative(project.createdAt)),roleBadge(card.role)));
}
function stat(iconName, tone, value, text) {
  return h('div.card.stat',h('div.icon-tile',{class:tone},icon(iconName)),h('div',h('strong',String(value)),h('small',text)));
}
function projectFields(project = {}) {
  return [
    field('Nombre del proyecto',textInput('name',{required:true,maxLength:120,value:project.name || '',placeholder:'Spot de lanzamiento',autofocus:true})),
    h('div.row',
      field('Cliente',textInput('client',{maxLength:120,value:project.client || '',placeholder:'Opcional'})),
      field('Fecha de entrega',h('input',{name:'dueDate',type:'date',value:project.dueDate || '',min:project.dueDate && project.dueDate < today() ? project.dueDate : today()}))),
    field('Descripción',h('textarea',{name:'description',maxLength:1000,placeholder:'Objetivo, formato de entrega, referencias…'},project.description || ''))
  ];
}
function projectBody(values) {
  const text = key => (values.get(key) || '').trim() || null;
  return {name:text('name'),client:text('client'),description:text('description'),dueDate:values.get('dueDate') || null};
}
async function newProjectDialog(space) {
  const created = await formDialog({
    title:'Nuevo proyecto',
    description:'Se crea en «' + space.name + '». Después podrás invitar a tu equipo y subir videos.',
    fields:projectFields(),
    submitText:'Crear proyecto',
    onSubmit:values => api('/workspaces/' + space.id + '/projects','POST',projectBody(values))
  });
  if (created?.id) { toast('Proyecto creado.'); await navigate('/projects/' + created.id); }
}
function projectBrowser(cards, emptyAction) {
  const holder = h('div');
  let filter = 'ACTIVE';
  let term = '';
  const filters = [['ACTIVE','Activos'],['IN_REVIEW','En revisión'],['CHANGES_REQUESTED','Con cambios'],['OVERDUE','Vencidos'],['APPROVED','Aprobados'],['ARCHIVED','Archivados'],['ALL','Todos']];
  const chips = h('div.chips');
  const grid = h('div.projects');
  const search = h('input',{type:'search',placeholder:'Buscar por nombre o cliente','aria-label':'Buscar proyectos'});
  search.oninput = () => { term = search.value.trim().toLowerCase(); draw(); };
  function matches(card) {
    const status = card.project.status;
    if (filter === 'ACTIVE' && status === 'ARCHIVED') return false;
    if (filter === 'OVERDUE' && !card.overdue) return false;
    if (!['ACTIVE','OVERDUE','ALL'].includes(filter) && status !== filter) return false;
    return !term || (card.project.name + ' ' + (card.project.client || '')).toLowerCase().includes(term);
  }
  function draw() {
    fill(chips,...filters.map(([value,text]) => {
      const count = cards.filter(card => value === 'ALL' ? true : value === 'ACTIVE' ? card.project.status !== 'ARCHIVED' :
        value === 'OVERDUE' ? card.overdue : card.project.status === value).length;
      if (!count && !['ACTIVE','ALL'].includes(value) && value !== filter) return null;
      return h('button.chip',{type:'button','aria-pressed':String(filter === value),onclick:() => { filter = value; draw(); }},text + ' · ' + count);
    }).filter(Boolean));
    const visible = cards.filter(matches);
    fill(grid,...visible.map(projectCard));
    if (emptyAction && filter !== 'ARCHIVED') grid.append(emptyAction());
    if (!visible.length && !emptyAction)
      fill(grid,h('div.card',{style:'grid-column:1/-1'},empty('folder',cards.length ? 'Sin resultados' : 'Aún no hay proyectos',
        cards.length ? 'Prueba con otro filtro o búsqueda.' : 'Cuando te inviten a un proyecto aparecerá aquí.')));
  }
  draw();
  holder.append(h('div.toolbar',chips,h('div.search',icon('search'),search)),grid);
  return holder;
}
async function dashboardView(content) {
  const cards = await api('/projects');
  const own = spaces.find(space => space.role === 'OWNER');
  const usage = own ? await api('/workspaces/' + own.id + '/usage').catch(() => null) : null;
  const active = cards.filter(card => card.project.status !== 'ARCHIVED');
  const inReview = cards.filter(card => card.project.status === 'IN_REVIEW');
  const changes = cards.filter(card => card.project.status === 'CHANGES_REQUESTED');
  const overdue = cards.filter(card => card.overdue);
  const hour = new Date().getHours();
  const greeting = hour < 12 ? 'Buenos días' : hour < 19 ? 'Buenas tardes' : 'Buenas noches';
  const canCreate = own && usage && active.filter(card => card.project.workspaceId === own.id).length < usage.maxProjects;
  fill(content,
    pageHead({eyebrow:'Panel',title:greeting + ', ' + (me?.name?.split(' ')[0] || ''),
      text:'Esto es lo que necesita tu atención hoy.',
      actions:own && btn('Nuevo proyecto',() => canCreate ? newProjectDialog(own) : limitDialog(usage),{variant:'primary',iconName:'plus'})}),
    overdue.length ? banner(plural(overdue.length,'proyecto pasó','proyectos pasaron') + ' su fecha de entrega sin aprobarse.','danger','alert') : null,
    h('div.stats',
      stat('film','',active.length,'Proyectos activos'),
      stat('clock','amber',inReview.length,'Esperando revisión'),
      stat('edit','blue',changes.length,'Con cambios solicitados'),
      stat('alert',overdue.length ? 'red' : 'green',overdue.length,'Entregas vencidas')),
    projectBrowser(cards,canCreate ? () => h('button.project-card.new-card',{type:'button',onclick:() => newProjectDialog(own)},
      h('div.icon-tile',icon('plus')),h('strong','Nuevo proyecto'),h('small','Cliente, fecha de entrega y equipo')) : null));
}
async function limitDialog(usage) {
  if (await confirmDialog({title:'Llegaste al límite de tu plan',
    message:'Tu plan ' + (usage?.planName || '') + ' permite ' + plural(usage?.maxProjects || 0,'proyecto activo','proyectos activos') +
      '. Archiva un proyecto aprobado o mejora tu plan para crear más.',confirmText:'Ver planes'})) await navigate('/billing');
}

/* ---------- Espacio de trabajo ---------- */
function usageCard(usage, space) {
  const percent = usage.maxBytes ? usage.usedBytes / usage.maxBytes * 100 : 0;
  return h('div.card.card-pad.usage-card',
    h('div.row',h('div',h('h2','Plan ' + (usage.planName || label(usage.plan))),
      h('small',usage.planExpiresAt ? 'Vigente hasta ' + dateText(usage.planExpiresAt) : 'Sin vencimiento')),
      space?.role === 'OWNER' && btn(usage.plan === 'FREE' ? 'Mejorar plan' : 'Administrar plan',() => navigate('/billing'),
        {variant:usage.plan === 'FREE' ? 'primary' : '',iconName:'star',size:'sm'})),
    h('div',h('div.progress-label',h('span','Almacenamiento'),h('span',megabytes(usage.usedBytes) + ' de ' + megabytes(usage.maxBytes))),
      progressBar(percent,percent > 90 ? 'red' : percent > 70 ? 'amber' : '')),
    h('small','Hasta ' + plural(usage.maxProjects,'proyecto activo','proyectos activos') + ' · archivos de hasta ' + megabytes(usage.maxFileBytes)));
}
async function workspaceView(content, space) {
  const base = '/workspaces/' + space.id;
  const [usage,projects] = await Promise.all([api(base + '/usage'),api(base + '/projects')]);
  const today_ = today();
  const cards = projects.map(project => ({project,role:space.role === 'OWNER' ? 'OWNER' : 'MEMBER',workspaceName:space.name,
    overdue:Boolean(project.dueDate && project.dueDate < today_ && !readOnly(project.status))}));
  const active = projects.filter(project => project.status !== 'ARCHIVED').length;
  const canCreate = space.role === 'OWNER' && active < usage.maxProjects;
  fill(content,
    pageHead({eyebrow:'Espacio de trabajo',title:space.name,text:'Tu rol: ' + label(space.role),
      actions:space.role === 'OWNER' && btn('Nuevo proyecto',() => canCreate ? newProjectDialog(space) : limitDialog(usage),{variant:'primary',iconName:'plus'})}),
    h('div.grid-2',
      projectBrowser(cards,canCreate ? () => h('button.project-card.new-card',{type:'button',onclick:() => newProjectDialog(space)},
        h('div.icon-tile',icon('plus')),h('strong','Nuevo proyecto')) : null),
      h('div.stack',usageCard(usage,space),
        h('div.card.card-pad.stack',{style:'gap:10px'},h('h3','Cómo funciona'),
          ...['Crea un proyecto y define su fecha de entrega.','Invita a editores y revisores por correo.',
            'Sube versiones con notas de lo que cambió.','Revisa con observaciones sobre el fotograma.',
            'Aprueba cuando no queden observaciones abiertas.'].map((text,index) =>
            h('div',{style:'display:flex;gap:10px;align-items:flex-start'},h('span.badge.plain',String(index + 1)),h('p',{style:'font-size:13px'},text)))))));
}

/* ---------- Proyecto ---------- */
function stepper(status) {
  const current = status === 'CHANGES_REQUESTED' ? 'EDITING' : status;
  const index = flow.indexOf(current);
  const element = h('div.stepper');
  flow.forEach((step,position) => {
    if (position) element.append(h('div.step-line',{class:position <= index ? 'done' : ''}));
    const done = position < index || (position === index && step === 'ARCHIVED');
    const text = step === 'EDITING' && status === 'CHANGES_REQUESTED' ? 'Cambios solicitados' : label(step);
    element.append(h('div.step',{class:done ? 'done' : position === index ? 'current' : ''},
      h('span.dot',done ? icon('check') : String(position + 1)),text));
  });
  return element;
}
const auditVerbs = {
  PROJECT_CREATED:['plus','creó el proyecto'],
  PROJECT_UPDATED:['edit','actualizó los datos del proyecto'],
  PROJECT_DELETED:['trash','borró el proyecto'],
  VIDEO_CREATED:['film','creó un video'],
  VIDEO_DELETED:['trash','borró un video'],
  VERSION_DELETED:['trash','borró una versión'],
  ANNOTATION_CREATED:['flag','dejó una observación'],
  ANNOTATION_DELETED:['trash','borró una observación'],
  ANNOTATION_IN_PROGRESS:['clock','marcó una observación en curso'],
  ANNOTATION_RESOLVED:['check','resolvió una observación'],
  ANNOTATION_REOPENED:['refresh','reabrió una observación'],
  COMMENT_CREATED:['message','respondió en una conversación'],
  INVITATION_ACCEPTED:['users','se unió al proyecto'],
  MEMBER_REVOKED:['x','quitó a un integrante'],
};
function describeAudit(action) {
  const [code,...rest] = action.split(':');
  if (code === 'PROJECT_STATE') {
    const [from,to] = rest.join(':').split('->');
    return ['layers',['movió el proyecto de ',h('b',label(from)),' a ',h('b',label(to))],to === 'APPROVED' ? 'green' : to === 'CHANGES_REQUESTED' ? 'red' : ''];
  }
  if (code === 'PROJECT_DUE') return ['calendar',['cambió la entrega a ',h('b',rest[0] === 'sin fecha' ? 'sin fecha' : dayText(rest[0]))],'amber'];
  if (code === 'VERSION_UPLOADED') return ['upload',['publicó la ',h('b','versión ' + (rest[1] || '').replace('v',''))],'blue'];
  if (code === 'MEMBER_ADDED') return ['users',['agregó a ',h('b',rest[0]),' como ' + label(rest[1]).toLowerCase()],''];
  if (code === 'INVITATION_SENT') return ['mail',['invitó a ',h('b',rest[0]),' como ' + label(rest[1]).toLowerCase()],''];
  if (code === 'INVITATION_REVOKED') return ['x',['revocó la invitación de ',h('b',rest[0])],'red'];
  const known = auditVerbs[code];
  if (known) return [known[0],[known[1]],code === 'ANNOTATION_RESOLVED' ? 'green' : ''];
  return ['activity',[action.toLowerCase().replace(/_/g,' ')],''];
}
function activityList(records) {
  if (!records.length) return empty('activity','Sin actividad','Los cambios del proyecto aparecerán aquí.');
  return h('div.activity',records.map(record => {
    const [iconName,parts,tone] = describeAudit(record.action);
    return h('div.activity-item',h('div.icon-tile',{class:tone},icon(iconName)),
      h('div',h('p',h('b',record.actorName || 'Alguien'),' ',parts)),h('small',{title:dateText(record.createdAt)},relative(record.createdAt)));
  }));
}
function reviewSummaryCard(summary) {
  if (!summary.videos.length)
    return h('div.card.card-pad.stack',{style:'gap:8px'},h('h3','Revisión'),h('p',{style:'font-size:13px'},'Todavía no hay versiones publicadas para revisar.'));
  const tone = summary.unresolved ? (summary.open ? 'amber' : '') : 'green';
  return h('div.card.card-pad.stack',{style:'gap:14px'},
    h('div',{style:'display:flex;justify-content:space-between;align-items:baseline'},h('h3','Avance de la revisión'),h('strong',summary.progress + '%')),
    progressBar(summary.progress,tone),
    h('div.kv',h('span',h('span.badge.PENDING',plural(summary.open,'pendiente','pendientes'))),
      h('span',h('span.badge.IN_PROGRESS',summary.inProgress + ' en curso')),
      h('span',h('span.badge.RESOLVED',plural(summary.resolved,'resuelta','resueltas')))),
    h('small',summary.unresolved ? 'Para aprobar deben resolverse las observaciones de la última versión de cada video.' :
      'No quedan observaciones abiertas: el proyecto se puede aprobar.'));
}
async function changeState(project, next, summary) {
  const transition = projectTransitions.find(([from,to]) => from === project.status && to === next);
  const messages = {
    IN_REVIEW:'Los revisores recibirán un aviso para empezar a revisar la última versión.',
    CHANGES_REQUESTED:'El equipo de edición recibirá un aviso para atender las observaciones.',
    APPROVED:'El proyecto quedará en solo lectura: ya no se podrán subir versiones ni dejar observaciones.',
    ARCHIVED:'El proyecto dejará de contar como activo en tu plan. Podrás desarchivarlo después.'
  };
  if (next === 'APPROVED' && summary?.unresolved) {
    toast('Quedan ' + plural(summary.unresolved,'observación','observaciones') + ' sin resolver. Resuélvelas o solicita cambios.','error');
    return;
  }
  if (messages[next] && !(await confirmDialog({title:transition[3] + '?',message:messages[next],confirmText:transition[3]}))) return;
  await api('/projects/' + project.id + '/status','PATCH',{state:next});
  toast('El proyecto ahora está ' + label(next).toLowerCase() + '.');
  await renderRoute();
}
async function projectView(content, project, role, tab) {
  const base = '/projects/' + project.id;
  const [videos,summary] = await Promise.all([api(base + '/videos'),
    api(base + '/review-summary').catch(() => ({open:0,inProgress:0,resolved:0,unresolved:0,progress:100,videos:[]}))]);
  const editing = role === 'OWNER' || role === 'EDITOR';
  const editable = !readOnly(project.status);
  const transitions = projectTransitions.filter(([from,,roles]) => from === project.status && roles.includes(role));
  const actions = transitions.map(([,to,,text]) => btn(text,() => changeState(project,to,summary),{
    variant:to === 'APPROVED' ? 'success' : to === 'CHANGES_REQUESTED' ? 'danger' : to === 'IN_REVIEW' || to === 'EDITING' ? 'primary' : '',
    iconName:to === 'APPROVED' ? 'check' : to === 'IN_REVIEW' ? 'send' : to === 'CHANGES_REQUESTED' ? 'undo' : 'layers',
    title:to === 'APPROVED' && summary.unresolved ? 'Quedan observaciones sin resolver' : null}));
  const tabs = [['videos','film','Videos',videos.length],['team','users','Equipo'],['activity','activity','Actividad']];
  if (role === 'OWNER') tabs.push(['settings','settings','Ajustes']);
  if (!tabs.some(([id]) => id === tab)) tab = 'videos';
  const tabBar = h('div.tabs',{role:'tablist'},tabs.map(([id,iconName,text,count]) =>
    h('button.tab',{type:'button',role:'tab','aria-selected':String(id === tab),onclick:() => navigate(base + (id === 'videos' ? '' : '?tab=' + id),true)},
      icon(iconName),text,count != null && h('span.n',String(count)))));
  const panel = h('div');
  fill(content,
    pageHead({eyebrow:project.client || 'Proyecto',title:project.name,text:project.description,
      meta:[badge(project.status),dueChip(project),roleBadge(role)],actions}),
    project.status === 'CHANGES_REQUESTED' && editing ? banner('Los revisores pidieron cambios. Sube una versión nueva con notas de lo corregido y vuelve a enviarla a revisión.','warn','alert') : null,
    project.status === 'IN_REVIEW' && role === 'REVIEWER' ? banner('Este proyecto espera tu revisión. Abre la última versión de cada video y deja tus observaciones.','','flag') : null,
    readOnly(project.status) ? banner('El proyecto está ' + label(project.status).toLowerCase() + ' y se conserva en solo lectura.','','info') : null,
    h('div.card.card-pad',{style:'margin-bottom:22px'},stepper(project.status)),
    tabBar,panel);
  if (tab === 'videos') {
    const latestByVideo = new Map(summary.videos.map(item => [item.videoId,item]));
    const list = h('div.video-list',videos.map(video => {
      const latest = latestByVideo.get(video.id);
      const open = latest ? latest.open + latest.inProgress : 0;
      return h('button.video-card',{type:'button',onclick:() => navigate('/videos/' + video.id)},thumb(video.id,'play'),
        h('div.grow',h('h3',video.title),h('div.kv',
          h('span',icon('layers'),latest ? 'Versión ' + latest.version : 'Sin versiones'),
          latest && h('span',icon('flag'),open ? plural(open,'observación abierta','observaciones abiertas') : latest.resolved ? 'Todo resuelto' : 'Sin observaciones'),
          h('span',icon('clock'),'Creado ' + relative(video.createdAt)))),
        latest && btn('Revisar',event => { event.stopPropagation(); return navigate('/versions/' + latest.versionId); },{size:'sm',iconName:'play'}));
    }));
    const create = editing && editable ? btn('Nuevo video',async () => {
      const created = await formDialog({title:'Nuevo video',description:'Agrupa las versiones de una misma pieza (spot, teaser, corte final…).',
        fields:[field('Título',textInput('title',{required:true,maxLength:120,placeholder:'Spot 30 s',autofocus:true}))],submitText:'Crear video',
        onSubmit:values => api(base + '/videos','POST',{title:values.get('title').trim()})});
      if (created?.id) { toast('Video creado. Sube su primera versión.'); await navigate('/videos/' + created.id); }
    },{variant:'primary',iconName:'plus'}) : null;
    panel.append(h('div.grid-2',
      h('div.stack',h('div.toolbar',{style:'margin:0'},h('h2','Videos'),create),
        videos.length ? list : h('div.card',empty('film','Todavía no hay videos',editing ? 'Crea un video y sube su primera versión en MP4.' : 'El equipo de edición aún no sube contenido.'))),
      h('div.stack',reviewSummaryCard(summary),
        h('div.card.card-pad.stack',{style:'gap:10px'},h('h3','Detalles'),
          h('div.kv',{style:'flex-direction:column;gap:8px'},
            h('span',icon('calendar'),project.dueDate ? 'Entrega: ' + dayText(project.dueDate) : 'Sin fecha de entrega'),
            h('span',icon('user'),'Cliente: ' + (project.client || '—')),
            h('span',icon('clock'),'Creado el ' + dateText(project.createdAt)))))));
  } else if (tab === 'team') await teamPanel(panel,project,role,editable);
  else if (tab === 'activity') {
    const records = await api(base + '/audit').catch(error => { if (/rol|permit/i.test(error.message)) return null; throw error; });
    panel.append(h('div.card',h('div.card-head',h('div',h('h2','Actividad'),h('p','Quién hizo qué y cuándo.'))),
      records ? activityList(records) : empty('activity','Solo el propietario ve la actividad completa')));
  } else if (tab === 'settings') settingsPanel(panel,project);
}
async function teamPanel(panel, project, role, editable) {
  const base = '/projects/' + project.id;
  const data = await api(base + '/members');
  const list = h('div.list');
  for (const member of data.members) {
    list.append(h('div.list-item',avatar(member.name),
      h('div.grow',h('strong',member.name + (member.accountId === currentAccount() ? ' (tú)' : '')),h('small',member.email || '')),
      roleBadge(member.role),
      role === 'OWNER' && member.role !== 'OWNER' ? btn('',async () => {
        if (!(await confirmDialog({title:'¿Quitar a ' + member.name + '?',message:'Dejará de ver el proyecto y de recibir sus avisos.',confirmText:'Quitar',danger:true}))) return;
        await api(base + '/members/' + member.accountId,'DELETE');
        toast('Acceso revocado.');
        await renderRoute();
      },{variant:'ghost danger',iconName:'trash',size:'sm',title:'Quitar del proyecto'}) : null));
  }
  for (const invitation of data.invitations) {
    list.append(h('div.list-item',h('div.icon-tile',{style:'width:30px;height:30px;border-radius:50%'},icon('mail')),
      h('div.grow',h('strong',invitation.email),h('small','Invitación pendiente · vence ' + relative(invitation.expiresAt).replace('hace','en'))),
      roleBadge(invitation.role),
      role === 'OWNER' ? btn('',async () => {
        await api(base + '/invitations/' + invitation.id,'DELETE');
        toast('Invitación revocada.');
        await renderRoute();
      },{variant:'ghost danger',iconName:'x',size:'sm',title:'Revocar invitación'}) : null));
  }
  const invite = role === 'OWNER' && editable ? h('div.card.card-pad.stack',{style:'gap:14px'},
    h('div',h('h3','Invitar al equipo'),h('p',{style:'font-size:13px;margin-top:4px'},'Si la persona no tiene cuenta, recibirá un correo para unirse.')),
    formOf([field('Correo',h('input',{name:'email',type:'email',required:true,placeholder:'persona@correo.com'})),
      field('Rol',select('role',[['REVIEWER','Revisor · deja observaciones y aprueba'],['EDITOR','Editor · sube versiones y atiende notas']],'REVIEWER'))],
    'Enviar invitación',async (values,element) => {
      const result = await api(base + '/members','POST',Object.fromEntries(values));
      element.reset();
      toast(result.message);
      await renderRoute();
    },{iconName:'send'})) : null;
  panel.append(h('div.grid-2',
    h('div.card',h('div.card-head',h('div',h('h2','Equipo'),h('p',plural(data.members.length,'integrante','integrantes') +
      (data.invitations.length ? ' · ' + plural(data.invitations.length,'invitación pendiente','invitaciones pendientes') : '')))),list),
    h('div.stack',invite,h('div.card.card-pad.stack',{style:'gap:10px'},h('h3','Roles'),
      h('p',{style:'font-size:13px'},h('b','Propietario: '),'administra el proyecto, el equipo y el plan.'),
      h('p',{style:'font-size:13px'},h('b','Editor: '),'crea videos, sube versiones y atiende observaciones.'),
      h('p',{style:'font-size:13px'},h('b','Revisor: '),'deja observaciones, solicita cambios y aprueba.')))));
}
function settingsPanel(panel, project) {
  const base = '/projects/' + project.id;
  const archived = project.status === 'ARCHIVED';
  panel.append(h('div.grid-2',
    h('div.card',h('div.card-head',h('div',h('h2','Datos del proyecto'),h('p','Los cambios en la fecha de entrega se avisan al equipo.'))),
      h('div.card-body',archived ? empty('info','Proyecto archivado','Desarchívalo para editar sus datos.') :
        formOf(projectFields(project),'Guardar cambios',async values => {
          await api(base,'PATCH',projectBody(values));
          toast('Proyecto actualizado.');
          await renderRoute();
        },{iconName:'check'}))),
    h('div.card',{style:'border-color:rgba(255,107,107,.3)'},h('div.card-head',h('div',h('h2','Zona de peligro'),h('p','Acciones que no se pueden deshacer.'))),
      h('div.card-body.stack',{style:'gap:12px'},
        h('p',{style:'font-size:13px'},'Borrar el proyecto elimina sus videos, versiones y observaciones, y libera el almacenamiento.'),
        readOnly(project.status) ? h('small','Un proyecto aprobado o archivado está protegido y no se puede borrar.') : null,
        btn('Borrar proyecto',async () => {
          if (!(await confirmDialog({title:'¿Borrar «' + project.name + '»?',message:'Se borrarán todos sus videos, versiones y observaciones. Esta acción no se puede deshacer.',
            confirmText:'Borrar definitivamente',danger:true}))) return;
          await api(base,'DELETE');
          toast('Proyecto borrado. El espacio se liberará al terminar la limpieza de archivos.');
          await navigate('/',true);
        },{variant:'danger',iconName:'trash',disabled:readOnly(project.status)})))));
}

/* ---------- Video y versiones ---------- */
function duration(file) {
  return new Promise((resolve,reject) => {
    const probe = document.createElement('video');
    const url = URL.createObjectURL(file);
    const finish = result => {
      clearTimeout(timeout);
      URL.revokeObjectURL(url);
      if (Number.isSafeInteger(result) && result > 0) resolve(result);
      else reject(Error('No pudimos leer la duración. Selecciona un MP4 válido.'));
    };
    const timeout = setTimeout(() => finish(0),15000);
    probe.onloadedmetadata = () => finish(Math.round(probe.duration * 1000));
    probe.onerror = () => finish(0);
    probe.preload = 'metadata';
    probe.src = url;
  });
}
function uploadCard(video, nextNumber, maxFileBytes) {
  const fileInput = h('input',{type:'file',accept:'.mp4,video/mp4',hidden:true});
  const notes = h('textarea',{name:'changeNotes',maxLength:1000,placeholder:nextNumber > 1 ? 'Ej.: Corregí el color del plano 3 y subí el volumen de la locución.' : 'Opcional: contexto para los revisores.'});
  const chosen = h('div');
  const status = h('div',{hidden:true});
  let file = null;
  const zone = h('div.dropzone',{role:'button',tabindex:0},h('div.icon-tile',icon('upload')),
    h('strong','Arrastra tu MP4 aquí o haz clic para elegirlo'),
    h('small','El servidor comprueba el formato y lee la duración real' + (maxFileBytes ? ' · hasta ' + megabytes(maxFileBytes) : '')));
  const pick = selected => {
    if (!selected) return;
    if (!/\.mp4$/i.test(selected.name)) { toast('Selecciona un archivo MP4.','error'); return; }
    if (maxFileBytes && selected.size > maxFileBytes) { toast('El archivo supera el máximo de tu plan (' + megabytes(maxFileBytes) + ').','error'); return; }
    file = selected;
    fill(chosen,h('div.file-chosen',h('div.icon-tile',icon('film')),h('div.grow',h('strong',file.name),h('small',megabytes(file.size))),
      btn('',() => { file = null; chosen.replaceChildren(); zone.hidden = false; },{variant:'ghost',iconName:'x',size:'sm',title:'Quitar archivo'})));
    zone.hidden = true;
  };
  zone.onclick = () => fileInput.click();
  zone.onkeydown = event => { if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); fileInput.click(); } };
  zone.ondragover = event => { event.preventDefault(); zone.classList.add('over'); };
  zone.ondragleave = () => zone.classList.remove('over');
  zone.ondrop = event => { event.preventDefault(); zone.classList.remove('over'); pick(event.dataTransfer.files[0]); };
  fileInput.onchange = () => pick(fileInput.files[0]);
  const form = formOf([zone,fileInput,chosen,field(nextNumber > 1 ? '¿Qué cambió en esta versión?' : 'Notas para los revisores',notes),status],
    'Publicar versión ' + nextNumber,async () => {
      if (!file) throw Error('Elige el archivo MP4 de la versión.');
      const values = new FormData();
      values.set('file',file);
      if (notes.value.trim()) values.set('changeNotes',notes.value.trim());
      try { values.set('durationMs',String(await duration(file))); } catch {}
      const bar = progressBar(0);
      const text = h('small','Subiendo… 0%');
      status.hidden = false;
      fill(status,h('div.progress-label',text),bar);
      canLeavePage = () => window.confirm('La subida sigue en curso. ¿Salir de todos modos?');
      try {
        const uploaded = await upload('/videos/' + video.id + '/upload',values,ratio => {
          bar.firstChild.style.width = ratio * 100 + '%';
          text.textContent = ratio >= 1 ? 'Procesando en el servidor…' : 'Subiendo… ' + Math.round(ratio * 100) + '%';
        });
        canLeavePage = () => true;
        toast('Versión ' + uploaded.version + ' publicada. Avisamos al equipo.');
        await navigate('/versions/' + uploaded.id);
      } finally { canLeavePage = () => true; status.hidden = true; }
    },{iconName:'upload'});
  return h('div.card',h('div.card-head',h('div',h('h2','Nueva versión'),h('p','El equipo recibirá un aviso con tus notas.'))),h('div.card-body',form));
}
async function videoView(content, project, role, video) {
  const base = '/videos/' + video.id;
  const editable = !readOnly(project.status);
  const editing = role !== 'REVIEWER';
  const [versions,usage] = await Promise.all([api(base + '/versions'),
    editing ? api('/workspaces/' + project.workspaceId + '/usage').catch(() => null) : null]);
  const available = versions.filter(version => version.status === 'AVAILABLE');
  const latestId = available[0]?.id;
  const timeline = h('div.timeline-list',versions.map(version => {
    const latest = version.id === latestId;
    return h('div.card.version-card',{class:latest ? 'latest' : ''},
      h('div.version-num','v' + version.version),
      h('div',h('div',{style:'display:flex;gap:8px;align-items:center;flex-wrap:wrap'},h('h3','Versión ' + version.version),
        latest ? h('span.badge.APPROVED.plain','Última') : null,version.status !== 'AVAILABLE' ? badge(version.status) : null),
        h('div.kv',{style:'margin-top:4px'},h('span',icon('clock'),shortClock(version.durationMs)),h('span',icon('hd'),megabytes(version.sizeBytes)),
          h('span',{title:dateText(version.createdAt)},icon('upload'),relative(version.createdAt))),
        version.changeNotes ? h('p.notes',version.changeNotes) : null),
      h('div.actions',
        version.status === 'AVAILABLE' && btn(latest && editable ? 'Revisar' : 'Ver',() => navigate('/versions/' + version.id),{variant:latest ? 'primary' : '',iconName:'play',size:'sm'}),
        editing && editable && btn('',async () => {
          if (!(await confirmDialog({title:'¿Borrar la versión ' + version.version + '?',message:'Se borrarán también sus observaciones. Esta acción no se puede deshacer.',confirmText:'Borrar',danger:true}))) return;
          await api('/versions/' + version.id,'DELETE');
          toast('Versión borrada.');
          await renderRoute();
        },{variant:'ghost danger',iconName:'trash',size:'sm',title:'Borrar versión'})));
  }));
  fill(content,
    pageHead({eyebrow:project.name,title:video.title,text:plural(versions.length,'versión','versiones'),
      actions:[latestId && btn('Abrir sala de revisión',() => navigate('/versions/' + latestId),{variant:'primary',iconName:'play'}),
        editing && editable && btn('',async () => {
          if (!(await confirmDialog({title:'¿Borrar «' + video.title + '»?',message:'Se borrarán sus versiones y observaciones. Esta acción no se puede deshacer.',confirmText:'Borrar video',danger:true}))) return;
          await api(base,'DELETE');
          toast('Video borrado.');
          await navigate('/projects/' + project.id,true);
        },{variant:'danger',iconName:'trash',title:'Borrar video'})]}),
    h('div.grid-2',
      h('div.stack',h('h2','Historial de versiones'),versions.length ? timeline :
        h('div.card',empty('layers','Sin versiones todavía',editing ? 'Sube el MP4 para crear la primera versión.' : 'El equipo de edición aún no sube este video.'))),
      h('div.stack',editing && editable ? uploadCard(video,(versions[0]?.version || 0) + 1,usage?.maxFileBytes) :
        h('div.card.card-pad',h('p',editable ? 'Como revisor puedes abrir cualquier versión y dejar observaciones en la última.' : 'El proyecto está en solo lectura.')))));
}

/* ---------- Sala de revisión ---------- */
async function versionView(content, project, role, video, current) {
  const pageRevision = revision;
  const base = '/versions/' + current.id;
  const [versions,notes] = await Promise.all([api('/videos/' + video.id + '/versions'),api(base + '/annotations')]);
  if (revision !== pageRevision) return;
  const latest = versions.find(version => version.status === 'AVAILABLE');
  const editable = current.status === 'AVAILABLE' && latest?.id === current.id && !readOnly(project.status);
  const canTriage = editable && role !== 'REVIEWER';
  const actor = currentAccount();

  const switcher = select('version',versions.filter(version => version.status === 'AVAILABLE')
    .map(version => [version.id,'Versión ' + version.version + (version.id === latest?.id ? ' (última)' : '')]),current.id);
  switcher.onchange = () => navigate('/versions/' + switcher.value);
  const stats = h('div.meta');
  const head = h('div.review-head',
    h('div',h('div.eyebrow',{style:'font-size:12px;font-weight:650;letter-spacing:.08em;text-transform:uppercase;color:var(--accent-2)'},project.name),
      h('h1',video.title),stats),
    h('div.actions',h('div.version-switch',switcher),btn('Versiones',() => navigate('/videos/' + video.id),{variant:'ghost',iconName:'layers'})));

  const stage = h('div.stage');
  const player = h('video',{playsInline:true,preload:'metadata'});
  const svg = document.createElementNS('http://www.w3.org/2000/svg','svg');
  svg.setAttribute('viewBox','0 0 1000 1000');
  svg.setAttribute('preserveAspectRatio','none');
  const hint = h('div.drawing-hint',{hidden:true},'Dibuja sobre el fotograma');
  stage.append(player,svg,hint);
  const play = btn('',() => togglePlay(),{variant:'ghost',iconName:'play',title:'Reproducir (espacio)'});
  const time = h('output',clock(0),h('small',' / ' + clock(current.durationMs)));
  const addNote = editable ? btn('Nueva observación',() => drawDraft(),{variant:'primary',iconName:'plus',size:'sm',title:'Nueva observación (N)'}) : null;
  const controls = h('div.controls',play,
    btn('',() => step(-1000),{variant:'ghost',iconName:'back',size:'sm',title:'Retroceder 1 s (←)'}),
    btn('',() => step(1000),{variant:'ghost',iconName:'chevron',size:'sm',title:'Avanzar 1 s (→)'}),
    time,h('span.spacer'),
    editable ? null : h('span.badge',latest?.id !== current.id ? 'Versión anterior · solo lectura' : 'Solo lectura · ' + label(project.status)),
    addNote);
  const markers = h('div.markers');
  const seek = h('input',{type:'range',min:0,max:Math.max(0,current.durationMs - 1),value:0,'aria-label':'Posición del video'});
  const desk = h('div.desk',stage,controls,h('div.timeline',markers,seek),
    h('div.shortcuts',h('span',h('kbd','Espacio'),' reproducir'),h('span',h('kbd','←'),' ',h('kbd','→'),' 1 s'),
      h('span',h('kbd',','),' ',h('kbd','.'),' cuadro'),editable && h('span',h('kbd','N'),' nueva observación'),h('span',h('kbd','Esc'),' cancelar')));

  const draft = h('div.card',{hidden:true});
  const detail = h('div.card',{hidden:true});
  let filter = 'OPEN';
  const filterBar = h('div.note-filter');
  const noteList = h('div.note-list');
  const listCard = h('div.card',h('div.card-head',h('h3','Observaciones'),
    btn('',async () => { notes.splice(0,notes.length,...await api(base + '/annotations')); renderNotes(); toast('Observaciones actualizadas.','info'); },
      {variant:'ghost',iconName:'refresh',size:'sm',title:'Actualizar'})),filterBar,noteList);
  const side = h('aside.side',draft,detail,listCard);
  fill(content,head,
    current.changeNotes ? banner(h('span',h('b','Qué cambió en la versión ' + current.version + ': '),current.changeNotes),'','layers') : null,
    h('div.review-grid',desk,side));

  let drawing = false, mode = 'pen', active = null, strokes = [], colors = [], ink = '#fff058';
  let selected = null, draftTime = 0, selection = 0, textBox;
  canLeavePage = () => discardDraft(true);
  function fit() {
    if (!player.videoWidth || !stage.clientWidth) return;
    const {width,height} = stage.getBoundingClientRect();
    const ratio = Math.min(width / player.videoWidth,height / player.videoHeight);
    const frameWidth = player.videoWidth * ratio, frameHeight = player.videoHeight * ratio;
    for (const layer of [player,svg]) Object.assign(layer.style,{width:frameWidth + 'px',height:frameHeight + 'px',
      left:(width - frameWidth) / 2 + 'px',top:(height - frameHeight) / 2 + 'px'});
  }
  const observer = new ResizeObserver(() => { if (!stage.isConnected) observer.disconnect(); else fit(); });
  observer.observe(stage);
  player.addEventListener('loadedmetadata',fit);
  function paint() {
    svg.replaceChildren();
    svg.classList.toggle('drawing',drawing);
    hint.hidden = !drawing;
    const paths = drawing ? [...strokes,...(active ? [active.points] : [])] : selected?.paths || [];
    paths.forEach((points,index) => {
      if (points.length < 2) return;
      const line = document.createElementNS(svg.namespaceURI,'polyline');
      line.setAttribute('points',points.map(([x,y]) => x * 1000 + ',' + y * 1000).join(' '));
      line.setAttribute('vector-effect','non-scaling-stroke');
      const color = drawing ? (colors[index] || active?.color) : selected?.colors?.[index];
      if (/^#[0-9a-f]{6}$/i.test(color || '')) line.style.stroke = color;
      svg.append(line);
    });
    if (!drawing && selected && Number.isFinite(selected.x) && Number.isFinite(selected.y)) {
      const dot = document.createElementNS(svg.namespaceURI,'circle');
      dot.setAttribute('cx',selected.x * 1000);
      dot.setAttribute('cy',selected.y * 1000);
      dot.setAttribute('r','12');
      svg.append(dot);
    }
  }
  function clearDraft() {
    drawing = false; active = null; strokes = []; colors = [];
    draft.hidden = true;
    draft.replaceChildren();
    paint();
  }
  /** Descarta el borrador; si tiene contenido pide confirmación (sincrónica para poder bloquear la navegación). */
  function discardDraft(ask = true) {
    if (!drawing) return true;
    if (draft.querySelector('button[type="submit"]:disabled')) return false;
    const hasContent = strokes.length || active || textBox?.value.trim();
    if (ask && hasContent && !window.confirm('¿Descartar la observación sin guardar?')) return false;
    clearDraft();
    return true;
  }
  function position(event) {
    const rect = svg.getBoundingClientRect();
    const clamp = value => Math.round(Math.max(0,Math.min(1,value)) * 1000) / 1000;
    return [clamp((event.clientX - rect.left) / rect.width),clamp((event.clientY - rect.top) / rect.height)];
  }
  svg.onpointerdown = event => {
    if (!drawing || active || event.button !== 0) return;
    const point = position(event);
    active = {id:event.pointerId,color:ink,points:[point,point]};
    svg.setPointerCapture(event.pointerId);
    paint();
  };
  svg.onpointermove = event => {
    if (active?.id !== event.pointerId) return;
    const point = position(event);
    if (mode === 'line') active.points[1] = point; else active.points.push(point);
    paint();
  };
  svg.onpointerup = event => {
    if (active?.id !== event.pointerId) return;
    strokes = [...strokes,active.points];
    colors.push(active.color);
    active = null;
    paint();
  };
  svg.onpointercancel = () => { active = null; paint(); };
  function jump(ms) {
    if (!player.src) throw Error('Espera a que el video termine de cargar.');
    player.pause();
    player.currentTime = ms / 1000;
    seek.value = ms;
    time.firstChild.textContent = clock(ms);
  }
  async function togglePlay() {
    if (!player.src) throw Error('El video todavía se está cargando.');
    if (!discardDraft()) return;
    if (player.paused) await player.play(); else player.pause();
  }
  function step(delta) {
    if (!player.src || drawing) return;
    jump(Math.max(0,Math.min(current.durationMs - 1,Math.round(player.currentTime * 1000) + delta)));
  }
  seek.oninput = () => {
    if (!discardDraft()) { seek.value = draftTime; return; }
    selected = null;
    paint();
    renderNotes();
    if (player.src) jump(Number(seek.value));
  };
  player.ontimeupdate = () => {
    const ms = Math.round(player.currentTime * 1000);
    time.firstChild.textContent = clock(ms);
    seek.value = ms;
  };
  const setPlayIcon = name => { fill(play,icon(name)); };
  player.onplay = () => { setPlayIcon('pause'); selected = null; paint(); renderNotes(); };
  player.onpause = () => setPlayIcon('play');
  player.onended = player.onpause;

  function drawDraft() {
    if (!editable) return;
    if (drawing) { textBox.focus(); return; }
    if (!player.videoWidth) throw Error('Espera a que el video esté listo.');
    player.pause();
    selected = null;
    detail.hidden = true;
    renderNotes();
    draftTime = Math.max(0,Math.min(current.durationMs - 1,Math.round(player.currentTime * 1000)));
    drawing = true;
    fit();
    paint();
    const pen = btn('',() => setMode('pen'),{size:'sm',iconName:'pen',title:'Lápiz libre'});
    const line = btn('',() => setMode('line'),{size:'sm',iconName:'line',title:'Línea recta'});
    const setMode = next => {
      mode = next;
      pen.setAttribute('aria-pressed',String(mode === 'pen'));
      line.setAttribute('aria-pressed',String(mode === 'line'));
    };
    setMode('pen');
    const palette = h('input',{type:'color',value:ink,title:'Color del trazo',oninput:() => { ink = palette.value; }});
    textBox = h('textarea',{name:'text',maxLength:2000,placeholder:'Describe lo que hay que cambiar en este instante…'});
    const form = formOf([field('Observación',textBox)],'Guardar observación',async values => {
      const text = values.get('text').trim();
      if (!text && !strokes.length) throw Error('Escribe la observación o dibuja sobre el video.');
      const annotation = await api(base + '/annotations','POST',{timestampMs:draftTime,text,
        geometryJson:strokes.length ? JSON.stringify({paths:strokes,colors}) : null});
      if (revision !== pageRevision) return;
      notes.push(annotation);
      notes.sort((a,b) => a.timestampMs - b.timestampMs);
      clearDraft();
      filter = 'OPEN';
      toast('Observación guardada. Avisamos al equipo.');
      await openNote(annotation);
    },{iconName:'check',cancel:btn('Descartar',() => discardDraft(),{variant:'ghost'})});
    textBox.addEventListener('keydown',event => { if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) form.requestSubmit(); });
    fill(draft,h('div.card-head',h('div',h('h3','Nueva observación'),h('small','En ' + clock(draftTime))),h('span.badge.PENDING','Borrador')),
      h('div.card-body.stack',{style:'gap:12px'},
        h('div.draw-tools',pen,line,palette,h('span.spacer',{style:'flex:1'}),
          btn('',() => { strokes.pop(); colors.pop(); paint(); },{size:'sm',variant:'ghost',iconName:'undo',title:'Deshacer trazo'}),
          btn('',() => { strokes = []; colors = []; paint(); },{size:'sm',variant:'ghost',iconName:'trash',title:'Limpiar dibujo'})),
        form));
    draft.hidden = false;
    textBox.focus();
  }
  function pathsFor(note) {
    try {
      const paths = JSON.parse(note.geometryJson)?.paths;
      return Array.isArray(paths) ? paths.filter(path => Array.isArray(path) && path.every(point =>
        Array.isArray(point) && point.length === 2 && point.every(value => Number.isFinite(value) && value >= 0 && value <= 1))) : [];
    } catch { return []; }
  }
  async function openNote(note) {
    if (!discardDraft()) return;
    jump(note.timestampMs);
    selected = {...note,paths:pathsFor(note)};
    try { selected.colors = JSON.parse(note.geometryJson)?.colors; } catch {}
    paint();
    renderNotes();
    const request = ++selection;
    const endpoint = '/annotations/' + note.id;
    const thread = h('div.thread');
    const triage = canTriage ? (noteStates[note.status] || []).map(state => btn(noteActions[state],async () => {
      const updated = await api(endpoint + '/status','PATCH',{state});
      Object.assign(note,updated);
      toast('Observación ' + label(state).toLowerCase() + '.');
      if (request === selection) await openNote(note); else renderNotes();
    },{size:'sm',variant:state === 'RESOLVED' ? 'success' : '',iconName:state === 'RESOLVED' ? 'check' : state === 'REOPENED' ? 'refresh' : 'clock'})) : [];
    const remove = editable && (role === 'OWNER' || note.authorId === actor) ? btn('',async () => {
      if (!(await confirmDialog({title:'¿Borrar esta observación?',message:'Se ocultarán también sus respuestas.',confirmText:'Borrar',danger:true}))) return;
      await api(endpoint,'DELETE');
      notes.splice(notes.findIndex(entry => entry.id === note.id),1);
      selected = null; selection++; detail.hidden = true;
      paint(); renderNotes();
      toast('Observación borrada.');
    },{size:'sm',variant:'ghost danger',iconName:'trash',title:'Borrar observación'}) : null;
    const reply = editable ? formOf([h('textarea',{name:'text',required:true,maxLength:2000,placeholder:'Responder…',style:'min-height:64px'})],
      'Responder',async (values,element) => {
        const comment = await api(endpoint + '/comments','POST',{text:values.get('text').trim()});
        thread.append(commentView(comment));
        element.reset();
      },{iconName:'send',variant:''}) : null;
    fill(detail,
      h('div.card-head',h('div',{style:'display:flex;gap:10px;align-items:center'},avatar(note.authorName || 'Cuenta','sm'),
        h('div',h('strong',{style:'font-size:13px;display:block'},note.authorName || 'Cuenta'),h('small',clock(note.timestampMs) + ' · ' + relative(note.createdAt)))),
        h('div.actions',badge(note.status),remove,
          btn('',() => { selected = null; selection++; detail.hidden = true; paint(); renderNotes(); },{size:'sm',variant:'ghost',iconName:'x',title:'Cerrar'}))),
      h('div.card-body.stack',{style:'gap:14px'},
        h('p.detail-text',note.text || 'Dibujo sobre el fotograma'),
        triage.length ? h('div.actions',triage) : null,
        h('div',h('small',{style:'display:block;margin-bottom:8px;font-weight:600'},'Conversación'),thread),
        reply));
    detail.hidden = false;
    const comments = await api(endpoint + '/comments');
    if (request !== selection || revision !== pageRevision) return;
    if (!comments.length) thread.append(h('small','Sin respuestas todavía.'));
    for (const comment of comments) thread.append(commentView(comment));
  }
  function commentView(comment) {
    return h('div.comment',avatar(comment.authorName || 'Cuenta','sm'),
      h('div.bubble',h('strong',comment.authorName || 'Cuenta'),' ',h('small',relative(comment.createdAt)),h('p',comment.text)));
  }
  function renderNotes() {
    const counts = {OPEN:0,RESOLVED:0,ALL:notes.length};
    for (const note of notes) counts[note.status === 'RESOLVED' ? 'RESOLVED' : 'OPEN']++;
    const percent = notes.length ? Math.round(counts.RESOLVED / notes.length * 100) : 100;
    fill(stats,h('span.badge.plain','Versión ' + current.version),h('span.badge.plain',shortClock(current.durationMs)),
      notes.length ? h('span.badge',{class:counts.OPEN ? 'PENDING' : 'RESOLVED'},counts.OPEN ? plural(counts.OPEN,'abierta','abiertas') : 'Todo resuelto') : null,
      notes.length ? h('span',{style:'display:inline-flex;gap:8px;align-items:center;font-size:12px;color:var(--muted)'},
        h('span',{style:'width:90px'},progressBar(percent,counts.OPEN ? '' : 'green')),percent + '%') : null);
    fill(filterBar,...[['OPEN','Abiertas'],['RESOLVED','Resueltas'],['ALL','Todas']].map(([value,text]) =>
      h('button.chip',{type:'button','aria-pressed':String(filter === value),onclick:() => { filter = value; renderNotes(); }},text + ' · ' + counts[value])));
    const visible = notes.filter(note => filter === 'ALL' || (filter === 'RESOLVED') === (note.status === 'RESOLVED'));
    fill(noteList,...visible.map(note => h('button.note',{type:'button','aria-pressed':String(selected?.id === note.id),
      class:note.status === 'RESOLVED' ? 'resolved' : '',onclick:() => run(null,() => openNote(note))},
      h('span.time',shortClock(note.timestampMs)),
      h('div',h('div.text',note.text || 'Dibujo sobre el fotograma'),
        h('div.by',h('small',note.authorName || 'Cuenta'),badge(note.status))))));
    if (!visible.length) noteList.append(empty(filter === 'RESOLVED' ? 'check' : 'flag',
      notes.length ? (filter === 'OPEN' ? '¡Nada pendiente!' : 'Nada por aquí') : 'Sin observaciones',
      notes.length ? null : editable ? 'Pausa el video en el instante exacto y pulsa «Nueva observación» o la tecla N.' : 'Esta versión no tiene observaciones.'));
    markers.replaceChildren();
    const groups = new Map();
    for (const note of notes) {
      const bin = Math.round(note.timestampMs / current.durationMs * 50) * 2;
      if (!groups.has(bin)) groups.set(bin,[]);
      groups.get(bin).push(note);
    }
    for (const [bin,group] of groups) {
      const note = group.find(entry => entry.id === selected?.id) || group[0];
      const state = group.every(entry => entry.status === 'RESOLVED') ? 'RESOLVED' : group.some(entry => ['PENDING','REOPENED'].includes(entry.status)) ? 'PENDING' : 'IN_PROGRESS';
      const flag = h('button.marker',{type:'button',class:state,'aria-pressed':String(group.some(entry => entry.id === selected?.id)),
        title:group.length === 1 ? 'Observación en ' + clock(note.timestampMs) : group.length + ' observaciones cercanas · pulsa para recorrerlas',
        onclick:() => run(null,() => {
          const index = group.findIndex(entry => entry.id === selected?.id);
          return openNote(group[(index + 1) % group.length]);
        })},group.length > 1 ? String(group.length) : icon(state === 'RESOLVED' ? 'check' : 'flag'));
      flag.style.left = bin + '%';
      markers.append(flag);
    }
  }
  renderNotes();
  const onKey = event => {
    if (!stage.isConnected) { document.removeEventListener('keydown',onKey); return; }
    if (event.target.closest('input,textarea,select,[contenteditable]') || document.querySelector('dialog[open]')) return;
    const fps = 1000 / 30;
    const actions = {' ':() => togglePlay(),k:() => togglePlay(),ArrowLeft:() => step(-1000),ArrowRight:() => step(1000),
      ',':() => step(-fps),'.':() => step(fps),n:() => drawDraft(),Escape:() => drawing ? discardDraft() : (selected = null, detail.hidden = true, paint(), renderNotes())};
    const action = actions[event.key.length === 1 ? event.key.toLowerCase() : event.key];
    if (!action) return;
    event.preventDefault();
    run(null,action);
  };
  document.addEventListener('keydown',onKey);
  if (current.status === 'AVAILABLE') {
    // Enlace firmado y temporal: el navegador reproduce por rangos sin descargar todo el archivo.
    const link = await api(base + '/stream');
    if (revision !== pageRevision) return;
    player.src = link.url;
  }
  const focusNote = new URLSearchParams(location.hash.split('?')[1] || '').get('note');
  if (focusNote) {
    const note = notes.find(entry => entry.id === focusNote);
    if (note) player.addEventListener('loadedmetadata',() => run(null,() => openNote(note)),{once:true});
  }
}

/* ---------- Notificaciones ---------- */
async function notificationsView(content) {
  const items = await api('/notifications');
  const open = async item => {
    if (!item.read) { await api('/notifications/' + item.id + '/read','POST').catch(() => {}); refreshUnread(); }
    if (item.link) await navigate(item.link);
    else { item.read = true; draw(); }
  };
  const list = h('div.list');
  function draw() {
    fill(list,...items.map(item => {
      const kind = /aprob/i.test(item.message) ? ['check','green'] : /observaci|respondi/i.test(item.message) ? ['flag','amber'] :
        /versión/i.test(item.message) ? ['upload','blue'] : /venci|plan|pago/i.test(item.message) ? ['card','red'] :
        /invit|agreg|acept/i.test(item.message) ? ['users',''] : ['bell',''];
      return h('div.list-item',{class:(item.read ? '' : 'unread') + (item.link || !item.read ? ' clickable' : ''),onclick:() => run(null,() => open(item))},
        h('div.icon-tile',{class:kind[1],style:'width:36px;height:36px'},icon(kind[0])),
        h('div.grow',h('strong',{style:'white-space:normal;font-weight:' + (item.read ? 500 : 650)},item.message),h('small',{title:dateText(item.createdAt)},relative(item.createdAt))),
        item.link ? icon('chevron') : null);
    }));
  }
  draw();
  fill(content,
    pageHead({eyebrow:'Bandeja',title:'Notificaciones',text:unread ? plural(unread,'aviso sin leer','avisos sin leer') : 'Estás al día.',
      actions:items.some(item => !item.read) && btn('Marcar todo como leído',async () => {
        await api('/notifications/read-all','POST');
        unread = 0;
        await renderRoute();
      },{iconName:'check'})}),
    h('div.card',items.length ? list : empty('bell','No tienes notificaciones','Te avisaremos cuando haya versiones nuevas, observaciones o cambios de estado.')));
  refreshUnread();
}

/* ---------- Plan y facturación ---------- */
async function billingView(content) {
  const space = spaces.find(item => item.role === 'OWNER');
  if (!space) throw Error('No tienes un espacio propio.');
  const data = await api('/workspaces/' + space.id + '/billing');
  const plans = h('div.plans',data.plans.map(plan => {
    const current = plan.id === data.usage.plan;
    const features = [megabytes(plan.maxStorageBytes) + ' de almacenamiento',plural(plan.maxActiveProjects,'proyecto activo','proyectos activos'),
      'Archivos de hasta ' + megabytes(plan.maxFileBytes),'Colaboradores ilimitados','Observaciones con dibujo y conversación'];
    const action = !plan.priceCents ? h('span.btn',{style:'pointer-events:none;opacity:.7'},current ? 'Plan actual' : 'Incluido') :
      btn((current ? 'Renovar' : 'Elegir ' + plan.name) + (data.provider === 'paypal' ? ' con PayPal' : ''),async () => {
        const checkout = await api('/workspaces/' + space.id + '/billing/checkout','POST',{plan:plan.id});
        toast('Redirigiendo al pago…','info');
        location.href = checkout.approvalUrl;
      },{variant:current ? '' : 'primary'});
    return h('div.card.plan',{class:(current ? 'current ' : '') + (plan.id === 'PRO' && !current ? 'featured' : '')},
      h('div',h('h2',plan.name),current && h('small','Tu plan actual')),
      h('div.price',plan.priceCents ? '$' + plan.price : 'Gratis',plan.priceCents ? h('small',' / ' + plan.periodDays + ' días') : null),
      h('ul',features.map(text => h('li',icon('check'),text))),
      action,
      current && plan.priceCents ? h('small','Renovar suma ' + plan.periodDays + ' días a tu vigencia actual.') : null);
  }));
  const rows = data.payments.map(payment => h('tr',
    h('td',dateText(payment.completedAt || payment.createdAt)),h('td',label(payment.plan)),
    h('td.num','$' + (payment.amountCents / 100).toFixed(2) + ' ' + payment.currency),
    h('td',payment.provider === 'paypal' ? 'PayPal' : 'Simulado'),h('td',badge(payment.status))));
  fill(content,
    pageHead({eyebrow:space.name,title:'Plan y facturación',text:'Paga por periodos, sin suscripción automática. Al vencer, el espacio vuelve a Free y tus videos se conservan.'}),
    data.provider === 'simulated' ? banner('Modo demostración: los pagos son simulados y no se cobra dinero real.','warn','info') :
      config.paypalMode === 'sandbox' ? banner('PayPal en modo sandbox: usa una cuenta de prueba de PayPal Developer.','warn','info') : null,
    h('div.stack',{style:'gap:24px'},
      usageCard(data.usage,null),
      plans,
      h('div.card',h('div.card-head',h('h2','Historial de pagos')),
        data.payments.length ? h('div',{style:'overflow-x:auto'},h('table',h('thead',h('tr',['Fecha','Plan','Monto','Medio','Estado'].map(text => h('th',text)))),h('tbody',rows))) :
          empty('card','Todavía no hay pagos','Cuando mejores tu plan, tus comprobantes aparecerán aquí.'))));
}
/** Retorno desde la pasarela: ?payment=ID (&cancelled=1 | &simulated=1). La confirmación la hace el servidor. */
async function handlePaymentReturn() {
  const query = new URLSearchParams(location.search);
  const paymentId = query.get('payment');
  if (!paymentId) return false;
  const clean = () => history.replaceState({frameDepth:0},'',location.pathname + '#/billing');
  if (!token && !(await refreshSession())) { clean(); return false; }
  const finish = async promise => {
    const result = await promise.catch(error => ({message:error.message,failed:true}));
    clean();
    await renderRoute();
    toast(result.message,result.failed ? 'error' : 'success');
  };
  if (query.get('cancelled')) { await finish(api('/billing/payments/' + paymentId + '/cancel','POST')); return true; }
  const layout = publicLayout();
  const card = h('div.auth-card');
  layout.append(h('div.auth',{style:'grid-template-columns:1fr'},h('section.auth-panel',card)));
  if (query.get('simulated')) {
    card.append(h('div.card.card-pad.stack',
      h('div.icon-tile',{style:'width:48px;height:48px'},icon('card')),
      h('div',h('h1','Pago de prueba'),h('p',{style:'margin-top:6px'},'Esta pantalla reemplaza a la pasarela mientras no configures PayPal. No se realiza ningún cobro real.')),
      btn('Confirmar pago de prueba',() => finish(api('/billing/payments/' + paymentId + '/capture','POST')),{variant:'primary block',iconName:'check'}),
      btn('Cancelar',() => finish(api('/billing/payments/' + paymentId + '/cancel','POST')),{variant:'ghost block'})));
    return true;
  }
  card.append(h('div.card.card-pad.stack',h('div.skeleton',{style:'height:6px'}),h('h1','Confirmando tu pago…'),
    h('p','Estamos verificando el pago con PayPal. No cierres esta ventana.')));
  await finish(api('/billing/payments/' + paymentId + '/capture','POST'));
  return true;
}

/* ---------- Perfil ---------- */
async function profileView(content) {
  const profile = await api('/me');
  me = profile;
  const passwordAttrs = {type:'password',required:true,minLength:10,autocomplete:'new-password'};
  const passwordFields = [];
  if (profile.hasPassword) passwordFields.push(field('Contraseña actual',h('input',{name:'currentPassword',type:'password',required:true,autocomplete:'current-password'})));
  passwordFields.push(h('div.row',field('Contraseña nueva',h('input',{name:'newPassword',...passwordAttrs})),field('Repite la contraseña',h('input',{name:'confirm',...passwordAttrs}))));
  fill(content,
    pageHead({eyebrow:'Cuenta',title:'Mi perfil'}),
    h('div.grid-2',
      h('div.stack',
        h('div.card',h('div.card-head',h('h2','Datos personales')),h('div.card-body',
          formOf([field('Nombre',textInput('name',{required:true,maxLength:120,value:profile.name})),
            field('Correo',h('input',{type:'email',value:profile.email,disabled:true}),'El correo identifica tu cuenta y no se puede cambiar.')],
          'Guardar',async values => {
            await api('/me','PATCH',{name:values.get('name').trim()});
            toast('Nombre actualizado.');
            await renderRoute();
          },{iconName:'check'}))),
        h('div.card',h('div.card-head',h('div',h('h2',profile.hasPassword ? 'Cambiar contraseña' : 'Crear contraseña'),
          h('p',profile.hasPassword ? 'Cerraremos tus otras sesiones por seguridad.' : 'Tu cuenta usa Google. Crea una contraseña para entrar también con tu correo.'))),
          h('div.card-body',formOf(passwordFields,'Actualizar contraseña',async (values,element) => {
            if (values.get('newPassword') !== values.get('confirm')) throw Error('Las contraseñas no coinciden.');
            const result = await api('/me/password','POST',{currentPassword:values.get('currentPassword') || null,newPassword:values.get('newPassword')});
            setToken(result.token);
            element.reset();
            toast('Contraseña actualizada. Cerramos tus otras sesiones.');
          },{iconName:'check'})))),
      h('div.card.card-pad.stack',{style:'justify-items:center;text-align:center;gap:10px'},
        avatar(profile.name,'lg'),h('h2',profile.name),h('small',profile.email),
        h('div.actions',{style:'justify-content:center'},profile.googleLinked ? h('span.badge.APPROVED','Vinculada con Google') : null,
          profile.hasPassword ? h('span.badge.plain','Con contraseña') : null),
        h('small',plural(spaces.length,'espacio','espacios') + ' de trabajo'))));
}

/* ---------- Navegación ---------- */
async function navigate(path, replace = false) {
  if (!canLeavePage()) return;
  const hash = '#' + path;
  if (location.hash !== hash) {
    const depth = replace ? 0 : (history.state?.frameDepth || 0) + 1;
    history[replace ? 'replaceState' : 'pushState']({frameDepth:depth},'',hash);
  }
  await renderRoute();
}
async function loadSession() {
  const [profile,access] = await Promise.all([me ? me : api('/me'),api('/workspace-access')]);
  me = profile;
  spaces = access;
  refreshUnread();
}
const authModes = ['login','register','forgot','reset'];
async function renderRoute() {
  const generation = ++navigationGeneration;
  const [rawPath,rawQuery = ''] = (location.hash.slice(1) || '/').split('?');
  const path = rawPath || '/';
  const query = new URLSearchParams(rawQuery);
  activeRoute = location.hash || '#/';
  resetPage();
  try {
    if (path === '/invite' && query.get('token')) sessionStorage.setItem('framenoteInvite',query.get('token'));
    if (!token && !['/reset','/forgot'].includes(path)) await refreshSession();
    if (generation !== navigationGeneration) return;
    if (!token) {
      let mode = path.slice(1);
      if (!authModes.includes(mode)) {
        mode = path === '/invite' ? 'register' : 'login';
        history.replaceState({frameDepth:0},'','#/' + mode);
        activeRoute = '#/' + mode;
      }
      authView(mode,query);
      return;
    }
    if (path === '/reset') { authView('reset',query); return; }
    if (path === '/invite') {
      const invitation = pendingInvitation();
      sessionStorage.removeItem('framenoteInvite');
      if (!invitation) return navigate('/',true);
      const access = await api('/invitations/accept','POST',{token:invitation});
      me = null;
      await navigate('/projects/' + access.project.id,true);
      toast('Te uniste al proyecto «' + access.project.name + '».');
      return;
    }
    if (['/spaces','/login','/register','/forgot'].includes(path)) {
      history.replaceState({frameDepth:0},'','#/');
      return renderRoute();
    }
    await loadSession();
    if (generation !== navigationGeneration) return;
    const home = {name:'Panel',path:'/'};
    const simple = {'/':[null,dashboardView],'/notifications':['Notificaciones',notificationsView],'/billing':['Plan y facturación',billingView],'/profile':['Mi perfil',profileView]};
    if (simple[path]) {
      const content = appLayout(simple[path][0] ? [home,{name:simple[path][0],path}] : [home]);
      loading(content);
      await simple[path][1](content);
      return;
    }
    const parts = path.split('/').filter(Boolean);
    if (parts[0] === 'spaces') {
      const space = spaces.find(item => item.id === parts[1]);
      if (!space) throw Error('No tienes acceso a este espacio.');
      const content = appLayout([home,{name:space.name,path}]);
      loading(content);
      await workspaceView(content,space);
      return;
    }
    let video,current,projectId;
    if (parts[0] === 'versions') {
      current = await api('/versions/' + parts[1]);
      video = await api('/videos/' + current.videoId);
      projectId = video.projectId;
    } else if (parts[0] === 'videos') {
      video = await api('/videos/' + parts[1]);
      projectId = video.projectId;
    } else if (parts[0] === 'projects') projectId = parts[1];
    else throw Error('La pantalla solicitada no existe.');
    const access = await api('/projects/' + projectId + '/access');
    if (generation !== navigationGeneration) return;
    const project = access.project;
    const space = spaces.find(candidate => candidate.id === project.workspaceId);
    const crumbs = [home];
    if (space) crumbs.push({name:space.name,path:'/spaces/' + space.id});
    crumbs.push({name:project.name,path:'/projects/' + project.id});
    if (video) crumbs.push({name:video.title,path:'/videos/' + video.id});
    if (current) crumbs.push({name:'Versión ' + current.version,path});
    const content = appLayout(crumbs,Boolean(current));
    loading(content);
    if (current) await versionView(content,project,access.role,video,current);
    else if (video) await videoView(content,project,access.role,video);
    else await projectView(content,project,access.role,parts[2] === 'audit' ? 'activity' : query.get('tab'));
  } catch (error) {
    if (generation !== navigationGeneration) return;
    if (!token) return;
    const content = shell?.content || appLayout([{name:'Panel',path:'/'}]);
    fill(content,h('div.card',{style:'margin-top:40px'},empty('alert','No se pudo abrir esta pantalla',error.message,
      btn('Volver al panel',() => navigate('/'),{variant:'primary',iconName:'home'}))));
  }
}
window.addEventListener('hashchange',() => {
  if (!canLeavePage()) {
    history.pushState(history.state,'',activeRoute);
    return;
  }
  renderRoute();
});
(async () => {
  try { config = await fetch('/api/config').then(response => response.ok ? response.json() : config); } catch {}
  if (!(await handlePaymentReturn().catch(error => { toast(error.message,'error'); return false; }))) await renderRoute();
})();
