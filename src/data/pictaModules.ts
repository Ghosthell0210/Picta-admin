export interface PictaApiModule {
  id: string;
  title: string;
  category: string;
  endpoint: string;
  roles: string[];
  summary: string;
}

export const PICTA_MODULES: PictaApiModule[] = [
  {
    id: 'dashboard',
    title: 'Panel de Control',
    category: 'General',
    endpoint: 'GET /v2/resumen/datos/',
    roles: ['Jefe de canal', 'Webmaster', 'Administrador', 'Editor de canal'],
    summary: 'Métricas generales y tiempo de sesión activo.'
  },
  {
    id: 'publicaciones',
    title: 'Mis videos y Subida Directa',
    category: 'Canales y contenido',
    endpoint: 'GET /v2/publicacion/ · POST /v1/publicacion/ · POST /v2/publicacion/proxy_nomad/',
    roles: ['Webmaster', 'Jefe de canal', 'Jefe Canal Especial', 'Administrador'],
    summary: 'Subida en segundo plano a s3.picta.cu, validación, publicación y conversión.'
  },
  {
    id: 'comentarios',
    title: 'Moderación de Comentarios',
    category: 'Interacciones',
    endpoint: 'GET /v2/comentario/ · POST/PATCH/DELETE /v1/comentario/',
    roles: ['Webmaster', 'Jefe de canal', 'Jefe Canal Especial', 'Administrador'],
    summary: 'Ocultar, publicar, responder y eliminar comentarios.'
  },
  {
    id: 'denuncias',
    title: 'Denuncias',
    category: 'Solicitudes y personas',
    endpoint: 'GET /v2/denuncia/ · POST /v1/estado_denuncia/',
    roles: ['Administrador'],
    summary: 'Revisión y cambio de estado (Pendiente, En proceso, No procede, Procesada).'
  },
  {
    id: 'approvals',
    title: 'Aprobaciones',
    category: 'Solicitudes y personas',
    endpoint: 'GET/PATCH /v2/aprobacion_solicitud/',
    roles: ['Administrador'],
    summary: 'Aprobar o rechazar solicitudes pendientes.'
  },
  {
    id: 'sugerencias',
    title: 'Sugerencias de contenido',
    category: 'Canales y contenido',
    endpoint: 'GET /v3/sugerencia_contenido/',
    roles: ['Jefe de canal', 'Jefe Canal Especial', 'Administrador'],
    summary: 'Sugerencias de contenido por tipología.'
  },
  {
    id: 'canal',
    title: 'Canales y Listas',
    category: 'Canales y contenido',
    endpoint: 'GET /v2/canal/ · GET /v2/lista_reproduccion_canal/',
    roles: ['Webmaster', 'Etecsa', 'Jefe de canal', 'Jefe Canal Especial', 'Administrador'],
    summary: 'Gestión de canales, listas de reproducción, series y temporadas.'
  },
  {
    id: 'live',
    title: 'Directas y Eventos',
    category: 'Canales y contenido',
    endpoint: 'GET /v2/publicacion/generar_clave/ · proxy_nomad end_live',
    roles: ['Webmaster', 'Transmisor', 'Administrador'],
    summary: 'Claves de emisión y control de transmisiones en vivo.'
  },
  {
    id: 'analytics',
    title: 'Reproducciones, Votos, Visitas y Descargas',
    category: 'Interacciones',
    endpoint: 'GET /v2/reproduccion/ · /v2/voto/ · /v2/visita/ · /v2/descarga/',
    roles: ['Administrador'],
    summary: 'Explorador paginado de interacciones y auditoría.'
  },
  {
    id: 'admin',
    title: 'Usuarios, Seguridad, Planes y Logs',
    category: 'Administración',
    endpoint: 'GET /v2/usuario/ · /v1/grupo/ · /v3/admin/plans/ · /v2/registro_accion/',
    roles: ['Administrador', 'Economico', 'Organizacion'],
    summary: 'Consulta directa de cuentas, grupos, planes, ventas y referidos.'
  }
];

export function filterPictaModules(
  modules: PictaApiModule[],
  category: string,
  query: string
): PictaApiModule[] {
  const q = query.trim().toLowerCase();
  return modules.filter((mod) => {
    const matchesCat = category === 'Todas' || mod.category === category;
    const matchesQuery =
      !q ||
      mod.title.toLowerCase().includes(q) ||
      mod.endpoint.toLowerCase().includes(q) ||
      mod.summary.toLowerCase().includes(q);
    return matchesCat && matchesQuery;
  });
}
