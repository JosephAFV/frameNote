
'use strict';
const view = document.querySelector('#view');
const nav = document.querySelector('#nav');
const notice = document.querySelector('#notice');
let token = sessionStorage.getItem('framenoteToken');
let config = {googleClientId:'',paymentsProvider:'simulated',paypalMode:''};
let mediaUrl;
let revision = 0;
let canLeavePage = () => true;
let activeRoute = location.hash || '#/spaces';
let navigationGeneration = 0;
let refreshing = null;
let unreadBadge;

const labels = {DRAFT:'Borrador',EDITING:'En edición',IN_REVIEW:'En revisión',CHANGES_REQUESTED:'Cambios solicitados',APPROVED:'Aprobado',ARCHIVED:'Archivado',PENDING:'Pendiente',IN_PROGRESS:'En curso',RESOLVED:'Resuelta',REOPENED:'Reabierta',OWNER:'Propietario',EDITOR:'Editor',REVIEWER:'Revisor',MEMBER:'Integrante',FREE:'Free',PRO:'Pro',STUDIO:'Studio',CREATED:'Iniciado',CAPTURED:'Pago recibido',COMPLETED:'Pagado',FAILED:'Fallido',CANCELLED:'Cancelado'};
// Mismas reglas que BusinessRules.projectTransitions en el backend (el servidor vuelve a validarlas).
const projectTransitions = [
  ['DRAFT','EDITING',['OWNER','EDITOR']],['CHANGES_REQUESTED','EDITING',['OWNER','EDITOR']],
  ['EDITING','IN_REVIEW',['OWNER','EDITOR']],['IN_REVIEW','CHANGES_REQUESTED',['OWNER','REVIEWER']],
  ['IN_REVIEW','APPROVED',['OWNER','REVIEWER']],['APPROVED','ARCHIVED',['OWNER']],
  ['APPROVED','EDITING',['OWNER']],['ARCHIVED','APPROVED',['OWNER']]
];
const noteStates = {PENDING:['IN_PROGRESS','RESOLVED'],IN_PROGRESS:['RESOLVED'],RESOLVED:['REOPENED'],REOPENED:['IN_PROGRESS','RESOLVED']};
const label = value => labels[value] || value;
const megabytes = bytes => {
  const mb = bytes / 1048576;
  return mb >= 1024 ? (mb / 1024).toFixed(mb >= 10240 ? 0 : 1) + ' GB' : mb.toFixed(mb < 10 ? 1 : 0) + ' MB';
};
const dateText = value => value ? new Date(value).toLocaleString('es-EC',{dateStyle:'medium',timeStyle:'short'}) : '';
function node(parent, tag, text) {
  const element = document.createElement(tag);
  if (text != null) element.textContent = text;
  parent.append(element);
  return element;
}
async function run(control, action) {
  if (control.disabled) return;
  control.disabled = true;
  notice.textContent = '';
  try { await action(); }
  catch (error) { notice.textContent = error.message; }
  finally { control.disabled = false; }
}
function button(parent, title, action) {
  const control = node(parent,'button',title);
  control.type = 'button';
  control.onclick = () => run(control,action);
  return control;
}
function input(form, title, name, type, options = {}) {
  const field = node(form,'label',title);
  const control = node(field,type === 'textarea' ? 'textarea' : 'input');
  Object.assign(control,{name,required:true},options);
  if (type !== 'textarea') control.type = type;
  form.insertBefore(field,form.querySelector('button[type="submit"]'));
  return control;
}
function form(parent, title, submit) {
  const element = node(parent,'form');
  const control = node(element,'button',title);
  control.type = 'submit';
  element.onsubmit = event => {
    event.preventDefault();
    const values = new FormData(element);
    run(control,() => submit(values));
  };
  return element;
}
function choose(form, title, name, options) {
  const select = node(node(form,'label',title),'select');
  select.name = name; form.insertBefore(select.parentElement,form.querySelector('button[type="submit"]'));
  for (const value of options) node(select,'option',label(value)).value = value;
  return select;
}
function setToken(value) {
  token = value || null;
  if (token) sessionStorage.setItem('framenoteToken',token);
  else sessionStorage.removeItem('framenoteToken');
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
function page(title) {
  canLeavePage = () => true;
  revision++;
  if (mediaUrl) { URL.revokeObjectURL(mediaUrl); mediaUrl = undefined; }
  view.replaceChildren();
  node(view,'h1',title);
  return node(view,'section');
}
async function signOut() {
  await fetch('/api/auth/logout',{method:'POST',credentials:'same-origin'}).catch(() => {});
  setToken(null);
  if (window.google?.accounts?.id) google.accounts.id.disableAutoSelect();
  await navigate('/login',true);
}
function pendingInvitation() { return sessionStorage.getItem('framenoteInvite') || undefined; }
/** Tras iniciar sesión: guarda el token y, si venía de una invitación, abre el proyecto. */
async function completeLogin(result) {
  setToken(result.token);
  sessionStorage.removeItem('framenoteInvite');
  if (result.invitationError) notice.textContent = 'Sesión iniciada, pero la invitación no pudo aceptarse: ' + result.invitationError;
  if (result.projectId) { await navigate('/projects/' + result.projectId,true); notice.textContent = 'Te uniste al proyecto.'; }
  else await navigate('/spaces',true);
}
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
async function googleButton(parent) {
  if (!config.googleClientId) return;
  const holder = node(parent,'div');
  holder.className = 'google-button';
  try {
    await loadGoogle();
    google.accounts.id.initialize({
      client_id: config.googleClientId,
      callback: response => run(holder,async () => {
        await completeLogin(await api('/auth/google','POST',{credential:response.credential,invitation:pendingInvitation()}));
      })
    });
    google.accounts.id.renderButton(holder,{theme:'filled_black',size:'large',text:'continue_with',shape:'pill',locale:'es',width:300});
    node(parent,'p','o con tu correo').className = 'divider';
  } catch (error) { holder.textContent = error.message; }
}
function authView(mode = 'login', query = new URLSearchParams()) {
  nav.replaceChildren();
  const titles = {login:'Inicia sesión',register:'Crea tu cuenta',forgot:'Recupera tu contraseña',reset:'Nueva contraseña'};
  const section = page(titles[mode]);
  section.className = 'auth';
  if (pendingInvitation() && ['login','register'].includes(mode))
    node(section,'p','Te invitaron a un proyecto. Inicia sesión o crea tu cuenta para unirte.').className = 'invite-banner';
  if (mode === 'forgot') {
    node(section,'p','Escribe tu correo y te enviaremos un enlace para crear una contraseña nueva.');
    const fields = form(section,'Enviar enlace',async values => {
      const result = await api('/auth/password/forgot','POST',Object.fromEntries(values));
      fields.reset();
      notice.textContent = result.message;
    });
    input(fields,'Correo','email','email',{autocomplete:'email'});
    button(section,'Volver a iniciar sesión',() => navigate('/login'));
    return;
  }
  if (mode === 'reset') {
    const resetToken = query.get('token');
    if (!resetToken) { node(section,'p','El enlace no es válido.'); button(section,'Solicitar otro',() => navigate('/forgot')); return; }
    const fields = form(section,'Guardar contraseña',async values => {
      if (values.get('password') !== values.get('confirm')) throw Error('Las contraseñas no coinciden.');
      const result = await api('/auth/password/reset','POST',{token:resetToken,password:values.get('password')});
      await navigate('/login',true);
      notice.textContent = result.message;
    });
    input(fields,'Contraseña nueva','password','password',{minLength:10,autocomplete:'new-password'});
    input(fields,'Repite la contraseña','confirm','password',{minLength:10,autocomplete:'new-password'});
    return;
  }
  const register = mode === 'register';
  node(section,'p','Organiza tus proyectos audiovisuales y revisa cada versión con tu equipo.');
  googleButton(section);
  const fields = form(section,register ? 'Registrarme' : 'Entrar',async values => {
    const body = Object.fromEntries(values);
    body.invitation = pendingInvitation();
    await completeLogin(await api('/auth/' + (register ? 'register' : 'login'),'POST',body));
  });
  if (register) input(fields,'Nombre','name','text',{autocomplete:'name',maxLength:120});
  input(fields,'Correo','email','email',{autocomplete:'email',placeholder:'tu@correo.com'});
  input(fields,'Contraseña','password','password',register ? {minLength:10,autocomplete:'new-password'} : {autocomplete:'current-password'});
  if (register) node(section,'small','Mínimo 10 caracteres. Al registrarte aceptas usar FrameNote de forma responsable.');
  const links = node(section,'div'); links.className = 'auth-links';
  button(links,register ? 'Ya tengo cuenta' : 'Crear cuenta',() => navigate(register ? '/login' : '/register'));
  if (!register) button(links,'Olvidé mi contraseña',() => navigate('/forgot'));
}
function empty(parent, items, message) {
  if (!items.length) node(parent,'p',message);
}
function usageBar(parent, usage) {
  const box = node(parent,'div'); box.className = 'usage';
  const percent = usage.maxBytes ? Math.min(100,usage.usedBytes / usage.maxBytes * 100) : 0;
  node(box,'strong','Plan ' + (usage.planName || label(usage.plan)));
  node(box,'span',megabytes(usage.usedBytes) + ' de ' + megabytes(usage.maxBytes) + ' · hasta ' + usage.maxProjects + ' proyecto(s) activo(s)');
  if (usage.planExpiresAt) node(box,'small','Vigente hasta ' + dateText(usage.planExpiresAt));
  const meter = node(box,'div'); meter.className = 'meter' + (percent > 90 ? ' full' : '');
  node(meter,'span').style.width = percent + '%';
  return box;
}
async function homeView() {
  const section = page('Espacios de trabajo');
  const spaces = await api('/workspace-access');
  empty(section,spaces,'Todavía no tienes espacios disponibles.');
  for (const space of spaces) {
    const row = node(section,'article'); row.className = 'resource-row';
    button(row,space.name + ' · ' + label(space.role),() => workspace(space));
  }
}
async function workspaceView(space) {
  const section = page(space.name);
  const base = '/workspaces/' + space.id;
  const [usage,projects] = await Promise.all([api(base + '/usage'),api(base + '/projects')]);
  const bar = usageBar(section,usage);
  if (space.role === 'OWNER') button(bar,usage.plan === 'FREE' ? '★ Mejorar plan' : 'Administrar plan',() => navigate('/billing')).classList.add('primary');
  const active = projects.filter(item => !['ARCHIVED'].includes(item.status)).length;
  if (space.role === 'OWNER') {
    if (active < usage.maxProjects) {
      const fields = form(section,'Crear proyecto',async values => project(space,await api(base + '/projects','POST',Object.fromEntries(values))));
      input(fields,'Nombre del proyecto','name','text',{maxLength:120});
    } else node(section,'p','Alcanzaste el límite de proyectos activos de tu plan. Mejora el plan o archiva un proyecto.');
  }
  node(section,'h2','Proyectos');
  empty(section,projects,'Aún no hay proyectos.');
  for (const item of projects) {
    const row = node(section,'article'); row.className = 'resource-row';
    button(row,item.name + ' · ' + label(item.status),() => project(space,item));
    if (space.role === 'OWNER') removalButton(row,'Borrar proyecto','/projects/' + item.id,
      '¿Borrar el proyecto «' + item.name + '», todos sus videos y versiones?','/spaces/' + space.id,
      !['APPROVED','ARCHIVED'].includes(item.status));
  }
}
async function membersPanel(section, item, role) {
  const data = await api('/projects/' + item.id + '/members');
  node(section,'h2','Equipo');
  const list = node(section,'div');
  for (const member of data.members) {
    const row = node(list,'div'); row.className = 'member-row';
    node(row,'span',member.name + (member.email ? ' · ' + member.email : ''));
    node(row,'small',label(member.role));
    if (role === 'OWNER' && member.role !== 'OWNER') {
      const control = button(row,'Quitar',async () => {
        if (!window.confirm('¿Quitar a ' + member.name + ' del proyecto?')) return;
        await api('/projects/' + item.id + '/members/' + member.accountId,'DELETE');
        await renderRoute();
        notice.textContent = 'Acceso revocado.';
      });
      control.classList.add('danger');
    }
  }
  for (const invitation of data.invitations) {
    const row = node(list,'div'); row.className = 'member-row pending';
    node(row,'span',invitation.email + ' · invitación pendiente');
    node(row,'small',label(invitation.role) + ' · vence ' + dateText(invitation.expiresAt));
    button(row,'Revocar',async () => {
      await api('/projects/' + item.id + '/invitations/' + invitation.id,'DELETE');
      await renderRoute();
    }).classList.add('danger');
  }
}
async function projectView(space,item) {
  const section = page(item.name);
  const base = '/projects/' + item.id;
  const [videos, access] = await Promise.all([api(base + '/videos'),api(base + '/access')]);
  const role = access.role;
  item = access.project;
  node(section,'p',label(item.status) + ' · Tu rol: ' + label(role));
  const editing = role === 'OWNER' || role === 'EDITOR';
  const editable = !['APPROVED','ARCHIVED'].includes(item.status);
  const transitions = projectTransitions.filter(([from,,roles]) => from === item.status && roles.includes(role)).map(([,to]) => to);
  if (transitions.length) {
    const fields = form(section,'Cambiar estado',async values => {
      await api(base + '/status','PATCH',Object.fromEntries(values));
      await renderRoute();
      notice.textContent = 'Estado actualizado.';
    });
    choose(fields,'Nuevo estado','state',transitions);
  }
  const actions = node(section,'div'); actions.className = 'review-tools';
  if (role === 'OWNER') {
    button(actions,'Ver actividad',() => navigate('/projects/' + item.id + '/audit'));
    removalButton(actions,'Borrar proyecto',base,'¿Borrar el proyecto «' + item.name + '», todos sus videos y versiones?','/spaces/' + space.id,editable);
  }
  if (editing && editable) {
    const fields = form(section,'Crear video',async values => video(space,item,await api(base + '/videos','POST',Object.fromEntries(values)),role));
    input(fields,'Título del video','title','text',{maxLength:120});
  }
  node(section,'h2','Videos');
  empty(section,videos,'Todavía no hay videos.');
  for (const entry of videos) {
    const row = node(section,'article'); row.className = 'resource-row';
    button(row,entry.title,() => video(space,item,entry,role));
    if (editing) removalButton(row,'Borrar video','/videos/' + entry.id,
      '¿Borrar el video «' + entry.title + '», sus versiones y observaciones?','/projects/' + item.id,editable);
  }
  await membersPanel(section,item,role);
  if (role === 'OWNER' && editable) {
    const fields = form(section,'Invitar',async values => {
      const result = await api(base + '/members','POST',Object.fromEntries(values));
      fields.reset();
      await renderRoute();
      notice.textContent = result.message;
    });
    input(fields,'Correo (con o sin cuenta en FrameNote)','email','email');
    choose(fields,'Rol','role',['EDITOR','REVIEWER']);
  }
}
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

async function videoView(space,item,entry,role) {
  const section = page(entry.title);
  const base = '/videos/' + entry.id;
  const editable = !['APPROVED','ARCHIVED'].includes(item.status);
  if (role !== 'REVIEWER') removalButton(section,'Borrar video',base,
    '¿Borrar el video «' + entry.title + '», sus versiones y observaciones?','/projects/' + item.id,editable);
  if (role !== 'REVIEWER' && editable) {
    node(section,'p','Selecciona un MP4. El servidor comprueba el formato y lee la duración real del archivo.');
    const progress = node(section,'progress');
    progress.max = 1; progress.value = 0; progress.hidden = true;
    const fields = form(section,'Subir versión',async values => {
      const file = values.get('file');
      if (!/\.mp4$/i.test(file.name)) throw Error('Selecciona un archivo MP4.');
      notice.textContent = 'Leyendo el video…';
      try { values.set('durationMs',String(await duration(file))); } catch { values.delete('durationMs'); }
      progress.hidden = false;
      const uploaded = await upload(base + '/upload',values,ratio => {
        progress.value = ratio;
        notice.textContent = 'Subiendo el video… ' + Math.round(ratio * 100) + '%';
      });
      progress.hidden = true;
      notice.textContent = 'Versión ' + uploaded.version + ' publicada.';
      await version(space,item,entry,role,uploaded);
    });
    input(fields,'Archivo MP4','file','file',{accept:'.mp4,video/mp4'});
  }
  const versions = await api(base + '/versions');
  node(section,'h2','Versiones');
  empty(section,versions,'Sube el archivo para crear la primera versión.');
  for (const entryVersion of versions) {
    const number = entryVersion.version;
    const row = node(section,'div'); row.className = 'version-row';
    button(row,'Versión ' + number + ' · ' + (entryVersion.durationMs / 1000).toFixed(1) + ' s · ' + megabytes(entryVersion.sizeBytes),
      () => version(space,item,entry,role,entryVersion));
    if (role !== 'REVIEWER') removalButton(row,'Borrar versión','/versions/' + entryVersion.id,
      '¿Borrar la versión ' + number + ' y sus observaciones?','/videos/' + entry.id,editable);
  }
}

async function versionView(space,item,entry,role,current) {
  const section = page('Sala de revisión');
  const pageRevision = revision;
  section.classList.add('review');
  const top = node(section,'div');
  top.className = 'review-top';
  const heading = node(top,'div');
  node(heading,'small',item.name + ' / Revisión audiovisual');
  node(heading,'h2',entry.title);
  button(top,'← Versiones',() => video(space,item,entry,role));
  const [versions,notes] = await Promise.all([
    api('/videos/' + entry.id + '/versions'), api('/versions/' + current.id + '/annotations')
  ]);
  if (revision !== pageRevision) return;
  if (role !== 'REVIEWER') removalButton(top,'Borrar esta versión','/versions/' + current.id,
    '¿Borrar esta versión y sus observaciones?','/videos/' + entry.id,
    !['APPROVED','ARCHIVED'].includes(item.status));
  const base = '/versions/' + current.id;
  const editable = current.status === 'AVAILABLE' && versions[0]?.id === current.id &&
    !['APPROVED','ARCHIVED'].includes(item.status);
  const layout = node(section,'div');
  layout.className = 'review-grid';
  const desk = node(layout,'div');
  desk.className = 'desk';
  const side = node(layout,'aside');
  const stage = node(desk,'div');
  stage.className = 'stage';
  const player = node(stage,'video');
  player.playsInline = true;
  const svg = document.createElementNS('http://www.w3.org/2000/svg','svg');
  svg.setAttribute('viewBox','0 0 1000 1000');
  svg.setAttribute('preserveAspectRatio','none');
  stage.append(svg);
  const toolbar = node(desk,'div');
  toolbar.className = 'review-tools';
  const play = button(toolbar,'▶ Reproducir',async () => {
    if (!player.src) throw Error('El video todavía se está cargando.');
    if (!discardDraft()) return;
    if (player.paused) await player.play();
    else player.pause();
  });
  const clock = node(toolbar,'output','00:00.000');
  const timeline = node(desk,'div');
  timeline.className = 'timeline';
  const markers = node(timeline,'div');
  markers.className = 'markers';
  const seek = node(timeline,'input');
  Object.assign(seek,{type:'range',min:0,max:Math.max(0,current.durationMs - 1),value:0});
  seek.setAttribute('aria-label','Posición del video');
  const time = ms => {
    const value = Math.max(0,Math.floor(ms));
    return String(Math.floor(value / 60000)).padStart(2,'0') + ':' +
      String(Math.floor(value / 1000) % 60).padStart(2,'0') + '.' + String(value % 1000).padStart(3,'0');
  };
  node(desk,'p','Las banderas marcan instantes con observaciones. Selecciona una para ver su dibujo y conversación.').className = 'review-hint';
  const foot = node(desk,'small','Versión ' + current.version + ' · ' + time(current.durationMs));
  const tools = node(desk,'div');
  tools.className = 'review-tools';
  const draft = node(side,'div');
  draft.className = 'draft';
  const detail = node(side,'div');
  const noteList = node(side,'div');
  let drawing = false;
  let mode = 'pen';
  let active = null;
  let strokes = []; let colors = []; let ink = "#fff058";
  let selected = null;
  let draftTime = 0;
  let selection = 0;
  let textBox;
  canLeavePage = discardDraft;
  function fit() {
    if (!player.videoWidth || !stage.clientWidth) return;
    const {width, height} = stage.getBoundingClientRect();
    const ratio = Math.min(width / player.videoWidth, height / player.videoHeight);
    const frameWidth = player.videoWidth * ratio;
    const frameHeight = player.videoHeight * ratio;
    for (const layer of [player, svg]) {
      Object.assign(layer.style, {
        width: frameWidth + 'px',
        height: frameHeight + 'px',
        left: (width - frameWidth) / 2 + 'px',
        top: (height - frameHeight) / 2 + 'px'
      });
    }
  }
  const observer = new ResizeObserver(() => {
    if (!stage.isConnected) observer.disconnect();
    else fit();
  });
  observer.observe(stage);
  const viewObserver = new MutationObserver(() => {
    if (!stage.isConnected) { observer.disconnect(); viewObserver.disconnect(); }
  });
  viewObserver.observe(view,{childList:true});
  player.addEventListener('loadedmetadata',fit);
  function paint() {
    svg.replaceChildren();
    svg.classList.toggle('drawing',drawing);
    const paths = drawing ? [...strokes,...(active ? [active.points] : [])] : selected?.paths || [];
    for (const [index,points] of paths.entries()) {
      if (points.length < 2) continue;
      const line = document.createElementNS(svg.namespaceURI,'polyline');
      line.setAttribute('points',points.map(([x,y]) => x * 1000 + ',' + y * 1000).join(' '));
      line.setAttribute('vector-effect','non-scaling-stroke');
      const color = drawing ? (colors[index] || active?.color) : selected?.colors?.[index];
      if (/^#[0-9a-f]{6}$/i.test(color || '')) line.style.stroke = color;
      svg.append(line);
    }
    if (!drawing && selected && Number.isFinite(selected.x) && Number.isFinite(selected.y)) {
      const dot = document.createElementNS(svg.namespaceURI,'circle');
      dot.setAttribute('cx',selected.x * 1000);
      dot.setAttribute('cy',selected.y * 1000);
      dot.setAttribute('r','12');
      svg.append(dot);
    }
  }
  function clearDraft() {
    drawing = false;
    active = null;
    strokes = []; colors = [];
    draft.replaceChildren();
    paint();
  }
  function discardDraft() {
    if (!drawing) return true;
    if (draft.querySelector('button[type="submit"]:disabled')) return false;
    const hasContent = strokes.length || active || textBox?.value.trim();
    if (hasContent && !window.confirm('¿Descartar la nota sin guardar?')) return false;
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
    if (mode === 'line') active.points[1] = point;
    else active.points.push(point);

    paint();
  };
  svg.onpointerup = event => {
    if (active?.id !== event.pointerId) return;
    const candidate = [...strokes,active.points];
    strokes = candidate; colors.push(active.color);

    active = null;
    paint();
  };
  svg.onpointercancel = () => { active = null; paint(); };
  function jump(ms) {
    if (!player.src) throw Error('Espera a que el video termine de cargar.');
    player.pause();
    player.currentTime = ms / 1000;
    seek.value = ms;
    clock.textContent = time(ms);
  }
  seek.oninput = () => {
    if (!discardDraft()) { seek.value = draftTime; return; }
    clearDraft();
    selected = null;
    paint();
    if (player.src) jump(Number(seek.value));
  };
  player.ontimeupdate = () => {
    const ms = Math.round(player.currentTime * 1000);
    clock.textContent = time(ms);
    seek.value = ms;
  };
  player.onplay = () => { play.textContent = 'Ⅱ Pausar'; selected = null; paint(); };
  player.onpause = () => { play.textContent = '▶ Reproducir'; };
  player.onended = player.onpause;
  function drawDraft() {
    if (drawing) { textBox.focus(); return; }
    if (!player.videoWidth) throw Error('Espera a que el video esté listo.');
    player.pause();
    selected = null;
    detail.replaceChildren();
    renderNotes();
    draftTime = Math.max(0,Math.min(current.durationMs - 1,Math.round(player.currentTime * 1000)));
    drawing = true;
    fit();
    paint();
    node(draft,'h3','Nueva nota · ' + time(draftTime));
    const actions = node(draft,'div');
    actions.className = 'review-tools';
    const pen = button(actions,'Lápiz',() => setMode('pen'));
    const line = button(actions,'Línea',() => setMode('line'));
    function setMode(next) {
      mode = next;
      pen.setAttribute('aria-pressed',String(mode === 'pen'));
      line.setAttribute('aria-pressed',String(mode === 'line'));
    }
    setMode('pen');
    const palette = node(node(actions,'label','Color del trazo'),'input');
    palette.type = 'color';
    palette.value = ink;
    palette.oninput = () => { ink = palette.value; };
    button(actions,'Limpiar dibujo',() => { strokes = []; colors = []; paint(); });
    button(actions,'Deshacer trazo',() => { strokes.pop(); colors.pop(); paint(); });
    button(actions,'Descartar nota',discardDraft);
    node(draft,'small','Dibuja sobre el fotograma, escribe una observación o combina ambos.');
    const fields = form(draft,'Guardar nota',async values => {
      const text = values.get('text').trim();
      if (!text && !strokes.length) throw Error('Escribe una nota o dibuja sobre el video.');
      const annotation = await api(base + '/annotations','POST',{
        timestampMs:draftTime,text,geometryJson:strokes.length ? JSON.stringify({paths:strokes,colors}) : null
      });
      if (revision !== pageRevision) return;
      notes.push(annotation);
      notes.sort((a,b) => a.timestampMs - b.timestampMs);
      clearDraft();
      renderNotes();
      await openNote(annotation);
    });
    textBox = input(fields,'Observación','text','textarea',{maxLength:2000,required:false});
    textBox.focus();
  }
  if (editable) button(tools,'＋ Nueva nota',drawDraft).classList.add('primary');
  else node(tools,'small','Solo lectura · ' + (versions[0]?.id !== current.id ? 'Versión anterior' : label(item.status)));
  button(tools,'Actualizar notas',async () => {
    const fresh = await api(base + '/annotations');
    notes.splice(0,notes.length,...fresh);
    renderNotes();
  });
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
    clearDraft();
    selected = {...note,paths:pathsFor(note)};
    try { selected.colors = JSON.parse(note.geometryJson)?.colors; } catch {}
    paint();
    renderNotes();
    const request = ++selection;
    detail.replaceChildren();
    node(detail,'h3',time(note.timestampMs) + ' · ' + label(note.status));
    node(detail,'small',(note.authorName || 'Cuenta') + ' · ' + dateText(note.createdAt));
    node(detail,'p',note.text || 'Dibujo sobre el fotograma');
    const endpoint = '/annotations/' + note.id;
    if (editable && role !== 'REVIEWER') {
      for (const state of noteStates[note.status] || []) button(detail,label(state),async () => {
        const updated = await api(endpoint + '/status','PATCH',{state});
        Object.assign(note,updated);
        if (request === selection) await openNote(note);
        else renderNotes();
      });
    }
    let actor;
    try { actor = JSON.parse(atob(token.split('.')[1].replace(/-/g,'+').replace(/_/g,'/'))).sub; } catch {}
    if (editable && (role === 'OWNER' || note.authorId === actor)) {
      button(detail,'Borrar nota',async () => {
        if (!window.confirm('¿Borrar esta nota y ocultar sus respuestas?')) return;
        await api(endpoint,'DELETE');
        notes.splice(notes.findIndex(entry => entry.id === note.id),1);
        if (selected?.id === note.id) { selected = null; selection++; detail.replaceChildren(); paint(); }
        renderNotes();
      });
    }
    const thread = node(detail,'div');
    const comments = await api(endpoint + '/comments');
    if (request !== selection || revision !== pageRevision) return;
    node(thread,'h3','Conversación');
    for (const comment of comments) renderComment(thread,comment);
    if (editable) {
      const fields = form(detail,'Responder',async values => {
        const comment = await api(endpoint + '/comments','POST',Object.fromEntries(values));
        renderComment(thread,comment);
        fields.reset();
      });
      input(fields,'Respuesta','text','textarea',{maxLength:2000});
    }
  }
  function renderNotes() {
    markers.replaceChildren();
    noteList.replaceChildren();
    node(noteList,'h3','Observaciones · ' + notes.length);
    empty(noteList,notes,'Las notas y los dibujos de esta versión aparecerán aquí.');
    const groups = new Map();
    for (const note of notes) {
      const item = button(noteList,(note.status === 'RESOLVED' ? '✓ ' : '') + time(note.timestampMs) + ' · ' + (note.text || 'Dibujo'),() => openNote(note));
      item.classList.add('note-item'); if (note.status === 'RESOLVED') item.classList.add('resolved');
      item.setAttribute('aria-pressed',String(selected?.id === note.id));
      const bin = Math.round(note.timestampMs / current.durationMs * 50) * 2;
      if (!groups.has(bin)) groups.set(bin,[]);
      groups.get(bin).push(note);
    }
    for (const [bin,group] of groups) {
      const note = group.find(entry => entry.id === selected?.id) || group[0];
      const flag = button(markers,group.length > 1 ? String(group.length) : '⚑',() => {
        const index = group.findIndex(entry => entry.id === selected?.id);
        return openNote(group[(index + 1) % group.length]);
      });
      if (group.every(entry => entry.status === 'RESOLVED')) { flag.classList.add('resolved'); if (group.length === 1) flag.textContent = '✓'; }
      flag.title = group.length === 1 ? 'Nota en ' + time(note.timestampMs) : group.length + ' notas cercanas · pulsa para recorrerlas';
      flag.setAttribute('aria-label',flag.title);
      flag.style.left = bin + '%';
    }
  }
  renderNotes();
  function renderComment(parent,comment) {
    const entry = node(parent,'p');
    node(entry,'strong',(comment.authorName || 'Cuenta') + ': ');
    entry.append(comment.text);
  }
  if (current.status === 'AVAILABLE') {
    foot.textContent += ' · Cargando video…';
    // Enlace firmado y temporal: el navegador reproduce por rangos sin descargar todo el archivo.
    const link = await api(base + '/stream');
    if (revision !== pageRevision) return;
    player.preload = 'metadata';
    player.src = link.url;
    foot.textContent = 'Versión ' + current.version + ' · ' + time(current.durationMs);
  }
}

function showRecords(title,records,format,back) {
  const section = page(title);
  button(section,'Volver',back);
  empty(section,records,'Todavía no hay registros.');
  for (const record of records) node(section,'p',format(record));
}
async function notificationsView() {
  const section = page('Notificaciones');
  const items = await api('/notifications');
  if (items.some(item => !item.read)) button(section,'Marcar todas como leídas',async () => {
    await api('/notifications/read-all','POST');
    await renderRoute();
  });
  empty(section,items,'No tienes notificaciones.');
  for (const item of items) {
    const row = node(section,'article'); row.className = 'resource-row notification' + (item.read ? '' : ' unread');
    const text = node(row,'div');
    node(text,'span',item.message);
    node(text,'small',' · ' + dateText(item.createdAt));
    if (!item.read) button(row,'Marcar leída',async () => {
      await api('/notifications/' + item.id + '/read','POST');
      row.classList.remove('unread');
      row.querySelector('button')?.remove();
      refreshUnread();
    });
  }
  refreshUnread();
}
async function ownedWorkspace() {
  const spaces = await api('/workspace-access');
  const own = spaces.find(space => space.role === 'OWNER');
  if (!own) throw Error('No tienes un espacio propio.');
  return own;
}
async function billingView() {
  const section = page('Plan y facturación');
  const space = await ownedWorkspace();
  const data = await api('/workspaces/' + space.id + '/billing');
  usageBar(section,data.usage);
  if (data.provider === 'simulated')
    node(section,'p','Modo demostración: los pagos son simulados y no se cobra dinero real. Configura PayPal para cobrar.').className = 'invite-banner';
  else if (config.paypalMode === 'sandbox')
    node(section,'p','PayPal en modo sandbox: usa una cuenta de prueba de PayPal Developer.').className = 'invite-banner';
  const grid = node(section,'div'); grid.className = 'plans';
  for (const plan of data.plans) {
    const card = node(grid,'article'); card.className = 'plan' + (plan.id === data.usage.plan ? ' current' : '');
    node(card,'h3',plan.name);
    node(card,'p',plan.priceCents ? '$' + plan.price + ' / ' + plan.periodDays + ' días' : 'Gratis').className = 'price';
    const features = node(card,'ul');
    node(features,'li',megabytes(plan.maxStorageBytes) + ' de almacenamiento');
    node(features,'li',plan.maxActiveProjects + ' proyecto(s) activo(s)');
    node(features,'li','Archivos de hasta ' + megabytes(plan.maxFileBytes));
    node(features,'li','Colaboradores ilimitados');
    if (!plan.priceCents) { node(card,'small',plan.id === data.usage.plan ? 'Plan actual' : 'Incluido'); continue; }
    const renew = plan.id === data.usage.plan;
    const action = (renew ? 'Renovar' : 'Elegir ' + plan.name) + (data.provider === 'paypal' ? ' con PayPal' : '');
    button(card,action,async () => {
      const checkout = await api('/workspaces/' + space.id + '/billing/checkout','POST',{plan:plan.id});
      notice.textContent = 'Redirigiendo al pago…';
      location.href = checkout.approvalUrl;
    }).classList.add('primary');
    if (renew) node(card,'small','Plan actual · renovar suma ' + plan.periodDays + ' días');
  }
  node(section,'h2','Historial de pagos');
  empty(section,data.payments,'Todavía no hay pagos.');
  for (const payment of data.payments) {
    const row = node(section,'div'); row.className = 'member-row';
    node(row,'span',label(payment.plan) + ' · $' + (payment.amountCents / 100).toFixed(2) + ' ' + payment.currency);
    node(row,'small',label(payment.status) + ' · ' + dateText(payment.completedAt || payment.createdAt) + ' · ' + payment.provider);
  }
}
async function profileView() {
  const section = page('Mi perfil');
  const me = await api('/me');
  node(section,'p',me.email + (me.googleLinked ? ' · vinculada con Google' : ''));
  const nameForm = form(section,'Guardar nombre',async values => {
    await api('/me','PATCH',Object.fromEntries(values));
    notice.textContent = 'Nombre actualizado.';
  });
  input(nameForm,'Nombre','name','text',{value:me.name,maxLength:120});
  node(section,'h2',me.hasPassword ? 'Cambiar contraseña' : 'Crear contraseña');
  if (!me.hasPassword) node(section,'p','Tu cuenta usa Google. Puedes crear una contraseña para entrar también con tu correo.');
  const passwordForm = form(section,'Actualizar contraseña',async values => {
    if (values.get('newPassword') !== values.get('confirm')) throw Error('Las contraseñas no coinciden.');
    const result = await api('/me/password','POST',{currentPassword:values.get('currentPassword') || null,newPassword:values.get('newPassword')});
    setToken(result.token);
    passwordForm.reset();
    notice.textContent = 'Contraseña actualizada. Cerramos tus otras sesiones.';
  });
  if (me.hasPassword) input(passwordForm,'Contraseña actual','currentPassword','password',{autocomplete:'current-password'});
  input(passwordForm,'Contraseña nueva','newPassword','password',{minLength:10,autocomplete:'new-password'});
  input(passwordForm,'Repite la contraseña','confirm','password',{minLength:10,autocomplete:'new-password'});
}
/** Retorno desde la pasarela: ?payment=ID (&cancelled=1 | &simulated=1). La confirmación la hace el servidor. */
async function handlePaymentReturn() {
  const query = new URLSearchParams(location.search);
  const paymentId = query.get('payment');
  if (!paymentId) return false;
  const clean = () => history.replaceState({frameDepth:0},'',location.pathname + '#/billing');
  if (!token && !(await refreshSession())) { clean(); return false; }
  if (query.get('cancelled')) {
    const result = await api('/billing/payments/' + paymentId + '/cancel','POST').catch(error => ({message:error.message}));
    clean(); await renderRoute(); notice.textContent = result.message;
    return true;
  }
  if (query.get('simulated')) {
    nav.replaceChildren();
    const section = page('Pago simulado');
    section.className = 'auth';
    node(section,'p','Esta pantalla reemplaza a la pasarela mientras no configures PayPal. No se realiza ningún cobro real.');
    const confirm = button(section,'Confirmar pago de prueba',async () => {
      const result = await api('/billing/payments/' + paymentId + '/capture','POST');
      clean(); await renderRoute(); notice.textContent = result.message;
    });
    confirm.classList.add('primary');
    button(section,'Cancelar',async () => {
      const result = await api('/billing/payments/' + paymentId + '/cancel','POST');
      clean(); await renderRoute(); notice.textContent = result.message;
    });
    return true;
  }
  const section = page('Confirmando tu pago…');
  node(section,'p','Estamos verificando el pago con PayPal. No cierres esta ventana.');
  try {
    const result = await api('/billing/payments/' + paymentId + '/capture','POST');
    clean(); await renderRoute(); notice.textContent = result.message;
  } catch (error) {
    clean(); await renderRoute(); notice.textContent = error.message;
  }
  return true;
}
async function refreshUnread() {
  if (!token || !unreadBadge) return;
  try {
    const {count} = await api('/notifications/unread-count');
    unreadBadge.textContent = count ? 'Notificaciones (' + count + ')' : 'Notificaciones';
  } catch {}
}
setInterval(refreshUnread,60000);

function home() { return navigate('/spaces'); }
function workspace(space) { return navigate('/spaces/' + space.id); }
function project(space,item) { return navigate('/projects/' + item.id); }
function video(space,item,entry,role) { return navigate('/videos/' + entry.id); }
function version(space,item,entry,role,current) { return navigate('/versions/' + current.id); }
function notifications() { return navigate('/notifications'); }

async function removeResource(path,message,destination) {
  if (!canLeavePage() || !window.confirm(message + ' Esta acción no se puede deshacer.')) return;
  await api(path,'DELETE');
  await navigate(destination,true);
  notice.textContent = 'Contenido eliminado. La cuota se actualizará al terminar la limpieza de sus archivos.';
}
function removalButton(parent,label,path,message,destination,editable) {
  const control = button(parent,label,() => removeResource(path,message,destination));
  control.classList.add('danger');
  if (!editable) {
    control.disabled = true;
    control.title = 'El proyecto aprobado o archivado está protegido como solo lectura.';
  }
}
async function navigate(path,replace = false) {
  if (!canLeavePage()) return;
  const hash = '#' + path;
  if (location.hash !== hash) {
    const depth = replace ? 0 : (history.state?.frameDepth || 0) + 1;
    history[replace ? 'replaceState' : 'pushState']({frameDepth:depth},'',hash);
  }
  await renderRoute();
}
function breadcrumbs(entries) {
  const trail = document.getElementById('breadcrumbs');
  trail.replaceChildren();
  if (entries.length > 1) button(trail,'← Atrás',() => {
    if (!canLeavePage()) return;
    if ((history.state?.frameDepth || 0) > 0) history.back();
    else return navigate(entries.at(-2).path,true);
  });
  for (const [index,entry] of entries.entries()) {
    if (index) node(trail,'span','/');
    if (index === entries.length - 1) node(trail,'strong',entry.name);
    else button(trail,entry.name,() => navigate(entry.path));
  }
}
function mainNav() {
  nav.replaceChildren();
  button(nav,'Inicio',home);
  unreadBadge = button(nav,'Notificaciones',notifications);
  button(nav,'Plan',() => navigate('/billing'));
  button(nav,'Perfil',() => navigate('/profile'));
  button(nav,'Salir',signOut);
  refreshUnread();
}
const publicRoutes = ['/login','/register','/forgot','/reset','/invite'];
async function renderRoute() {
  const generation = ++navigationGeneration;
  const [rawPath,rawQuery = ''] = (location.hash.slice(1) || '/spaces').split('?');
  const path = rawPath || '/spaces';
  const query = new URLSearchParams(rawQuery);
  activeRoute = location.hash || '#/spaces';
  const trail = document.getElementById('breadcrumbs');
  try {
    if (path === '/invite' && query.get('token')) sessionStorage.setItem('framenoteInvite',query.get('token'));
    if (!token && !['/reset','/forgot'].includes(path)) await refreshSession();
    if (generation !== navigationGeneration) return;
    if (!token) {
      trail.replaceChildren();
      let mode = path.slice(1);
      if (!['login','register','forgot','reset'].includes(mode)) {
        mode = path === '/invite' ? 'register' : 'login';
        history.replaceState({frameDepth:0},'','#/' + mode);
        activeRoute = '#/' + mode;
      }
      authView(mode,query);
      return;
    }
    if (path === '/reset') { trail.replaceChildren(); authView('reset',query); return; }
    mainNav();
    let entries = [{name:'Espacios de trabajo',path:'/spaces'}];
    if (path === '/invite') {
      const invitation = pendingInvitation();
      sessionStorage.removeItem('framenoteInvite');
      if (!invitation) return navigate('/spaces',true);
      const access = await api('/invitations/accept','POST',{token:invitation});
      await navigate('/projects/' + access.project.id,true);
      notice.textContent = 'Te uniste al proyecto «' + access.project.name + '».';
      return;
    }
    if (['/spaces','/login','/register','/forgot'].includes(path)) {
      if (path !== '/spaces') {
        history.replaceState({frameDepth:0},'','#/spaces');
        activeRoute = '#/spaces';
      }
      breadcrumbs(entries);
      await homeView();
      return;
    }
    const simple = {'/notifications':['Notificaciones',notificationsView],'/billing':['Plan y facturación',billingView],'/profile':['Mi perfil',profileView]};
    if (simple[path]) {
      breadcrumbs([...entries,{name:simple[path][0],path}]);
      await simple[path][1]();
      return;
    }
    const parts = path.split('/').filter(Boolean);
    if (parts[0] === 'spaces') {
      const spaces = await api('/workspace-access');
      const space = spaces.find(item => item.id === parts[1]);
      if (!space) throw Error('No tienes acceso a este espacio.');
      if (generation !== navigationGeneration) return;
      breadcrumbs([...entries,{name:space.name,path}]);
      await workspaceView(space);
      return;
    }
    let entry,current,projectId;
    if (parts[0] === 'versions') {
      current = await api('/versions/' + parts[1]);
      entry = await api('/videos/' + current.videoId);
      projectId = entry.projectId;
    } else if (parts[0] === 'videos') {
      entry = await api('/videos/' + parts[1]);
      projectId = entry.projectId;
    } else if (parts[0] === 'projects') projectId = parts[1];
    else throw Error('La pantalla solicitada no existe.');
    const access = await api('/projects/' + projectId + '/access');
    const item = access.project;
    const spaces = await api('/workspace-access');
    const space = spaces.find(candidate => candidate.id === item.workspaceId);
    if (!space) throw Error('No tienes acceso al espacio del proyecto.');
    if (generation !== navigationGeneration) return;
    entries.push({name:space.name,path:'/spaces/' + space.id},{name:item.name,path:'/projects/' + item.id});
    if (entry) entries.push({name:entry.title,path:'/videos/' + entry.id});
    if (current) entries.push({name:'Versión ' + current.version,path});
    if (parts[2] === 'audit') entries.push({name:'Actividad',path});
    breadcrumbs(entries);
    if (current) await versionView(space,item,entry,access.role,current);
    else if (entry) await videoView(space,item,entry,access.role);
    else if (parts[2] === 'audit') showRecords('Actividad del proyecto',await api('/projects/' + item.id + '/audit'),
      record => dateText(record.createdAt) + ' · ' + record.actorName + ' · ' + record.action,() => project(space,item));
    else await projectView(space,item);
  } catch (error) {
    if (generation !== navigationGeneration) return;
    notice.textContent = error.message;
    const section = page('No se pudo abrir esta pantalla');
    button(section,'Volver a mis espacios',home);
    breadcrumbs([{name:'Espacios de trabajo',path:'/spaces'},{name:'Recurso no disponible',path}]);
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
  if (!(await handlePaymentReturn().catch(error => { notice.textContent = error.message; return false; }))) await renderRoute();
})();
