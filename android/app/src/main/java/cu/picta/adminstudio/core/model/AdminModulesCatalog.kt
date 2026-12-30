package cu.picta.adminstudio.core.model

import cu.picta.adminstudio.core.network.PictaConfig

data class AdminModuleSpec(
    val id: String,
    val title: String,
    val category: String,
    val endpointUrl: String,
    val allowedRoles: List<String>,
    val description: String,
    val supportsNativeWorkflow: Boolean = false
)

object AdminModulesCatalog {
    val allModules: List<AdminModuleSpec> = listOf(
        AdminModuleSpec(
            id = "dashboard",
            title = "Panel de Control",
            category = "General",
            endpointUrl = "${PictaConfig.BASE_V2}/resumen/datos/",
            allowedRoles = listOf(
                "Webmaster", "Jefe de canal", "Editor de canal", "Editor de publicaciones",
                "Editor de Solicitud de canal", "Editor de Solicitud de vendedor",
                "Auditor de administración", "Curador de contenidos", "Etecsa",
                "Gestores de solicitudes", "Procesador de solicitud", "Transmisor",
                "Administrador", "Organizacion"
            ),
            description = "Métricas y resumen general de actividad",
            supportsNativeWorkflow = true
        ),
        AdminModuleSpec(
            id = "publicaciones",
            title = "Mis videos",
            category = "Canales y contenido",
            endpointUrl = "${PictaConfig.BASE_V2}/publicacion/",
            allowedRoles = listOf("Webmaster", "Jefe de canal", "Jefe Canal Especial", "Administrador"),
            description = "Subir, editar, publicar, convertir y gestionar descargas",
            supportsNativeWorkflow = true
        ),
        AdminModuleSpec(
            id = "comentarios",
            title = "Comentarios",
            category = "Interacciones",
            endpointUrl = "${PictaConfig.BASE_V2}/comentario/",
            allowedRoles = listOf("Webmaster", "Jefe de canal", "Jefe Canal Especial", "Administrador"),
            description = "Moderar, ocultar/publicar, responder y eliminar comentarios",
            supportsNativeWorkflow = true
        ),
        AdminModuleSpec(
            id = "denuncias",
            title = "Denuncias",
            category = "Solicitudes y personas",
            endpointUrl = "${PictaConfig.BASE_V2}/denuncia/",
            allowedRoles = listOf("Administrador"),
            description = "Revisar denuncias y cambiar estado (Pendiente, En proceso, No procede, Procesada)",
            supportsNativeWorkflow = true
        ),
        AdminModuleSpec(
            id = "approvals",
            title = "Aprobaciones",
            category = "Solicitudes y personas",
            endpointUrl = "${PictaConfig.BASE_V2}/aprobacion_solicitud/",
            allowedRoles = listOf("Administrador"),
            description = "Gestionar aprobaciones pendientes de solicitudes",
            supportsNativeWorkflow = true
        ),
        AdminModuleSpec(
            id = "sugerencias",
            title = "Sugerencias de contenido",
            category = "Canales y contenido",
            endpointUrl = "${PictaConfig.BASE_V3}/sugerencia_contenido/",
            allowedRoles = listOf("Jefe de canal", "Jefe Canal Especial", "Administrador"),
            description = "Consultar, crear y gestionar sugerencias de contenido",
            supportsNativeWorkflow = true
        ),
        AdminModuleSpec(
            id = "canal",
            title = "Canales",
            category = "Canales y contenido",
            endpointUrl = "${PictaConfig.BASE_V2}/canal/",
            allowedRoles = listOf("Webmaster", "Etecsa", "Jefe de canal", "Jefe Canal Especial", "Administrador"),
            description = "Listado y configuración de canales"
        ),
        AdminModuleSpec(
            id = "playlist",
            title = "Listas de Canal",
            category = "Canales y contenido",
            endpointUrl = "${PictaConfig.BASE_V2}/lista_reproduccion_canal/",
            allowedRoles = listOf("Webmaster", "Jefe de canal", "Jefe Canal Especial", "Etecsa", "Administrador"),
            description = "Listas de reproducción asociadas a canales"
        ),
        AdminModuleSpec(
            id = "series",
            title = "Series",
            category = "Canales y contenido",
            endpointUrl = "${PictaConfig.BASE_V2}/serie/",
            allowedRoles = listOf("Webmaster", "Jefe de canal", "Jefe Canal Especial", "Administrador"),
            description = "Catálogo de series del canal"
        ),
        AdminModuleSpec(
            id = "temporadas",
            title = "Temporadas",
            category = "Canales y contenido",
            endpointUrl = "${PictaConfig.BASE_V2}/temporada/",
            allowedRoles = listOf("Webmaster", "Jefe de canal", "Jefe Canal Especial", "Administrador"),
            description = "Temporadas vinculadas a series"
        ),
        AdminModuleSpec(
            id = "live",
            title = "Directas",
            category = "Canales y contenido",
            endpointUrl = "${PictaConfig.BASE_V2}/publicacion/?tipo=publicacion_en_vivo",
            allowedRoles = listOf("Webmaster", "Transmisor", "Administrador"),
            description = "Transmisiones en vivo y generación de claves de emisión"
        ),
        AdminModuleSpec(
            id = "tipologias",
            title = "Tipologías",
            category = "Canales y contenido",
            endpointUrl = "${PictaConfig.BASE_V1}/tipologia/",
            allowedRoles = listOf("Webmaster", "Administrador"),
            description = "Tipologías y modelos de publicación"
        ),
        AdminModuleSpec(
            id = "genero",
            title = "Géneros",
            category = "Canales y contenido",
            endpointUrl = "${PictaConfig.BASE_V2}/genero/",
            allowedRoles = listOf("Webmaster", "Administrador"),
            description = "Géneros audiovisuales"
        ),
        AdminModuleSpec(
            id = "user-playlist",
            title = "Listas de usuarios",
            category = "Canales y contenido",
            endpointUrl = "${PictaConfig.BASE_V2}/lista_reproduccion/",
            allowedRoles = listOf("Webmaster", "Administrador"),
            description = "Playlists creadas por usuarios"
        ),
        AdminModuleSpec(
            id = "portada",
            title = "Portada",
            category = "Canales y contenido",
            endpointUrl = "${PictaConfig.BASE_V1}/estilo/",
            allowedRoles = listOf("Administrador"),
            description = "Secciones y filtros de portada"
        ),
        AdminModuleSpec(
            id = "reproducciones",
            title = "Reproducciones",
            category = "Canales y contenido",
            endpointUrl = "${PictaConfig.BASE_V2}/reproduccion/",
            allowedRoles = listOf("Administrador"),
            description = "Historial y métricas de reproducciones"
        ),
        AdminModuleSpec(
            id = "downloads",
            title = "Descargas",
            category = "Interacciones",
            endpointUrl = "${PictaConfig.BASE_V2}/descarga/",
            allowedRoles = listOf("Administrador"),
            description = "Registro de descargas de usuarios"
        ),
        AdminModuleSpec(
            id = "votes",
            title = "Votos",
            category = "Interacciones",
            endpointUrl = "${PictaConfig.BASE_V2}/voto/",
            allowedRoles = listOf("Administrador"),
            description = "Me gusta / No me gusta por publicación"
        ),
        AdminModuleSpec(
            id = "visitas",
            title = "Visitas",
            category = "Interacciones",
            endpointUrl = "${PictaConfig.BASE_V2}/visita/",
            allowedRoles = listOf("Administrador"),
            description = "Registro de visitas"
        ),
        AdminModuleSpec(
            id = "notifications",
            title = "Notificaciones",
            category = "Interacciones",
            endpointUrl = "${PictaConfig.BASE_V2}/notificacion_api/",
            allowedRoles = listOf("Administrador"),
            description = "Notificaciones del sistema"
        ),
        AdminModuleSpec(
            id = "events",
            title = "Eventos",
            category = "Interacciones",
            endpointUrl = "${PictaConfig.BASE_V2}/publicacion/?tipo=evento",
            allowedRoles = listOf("Administrador"),
            description = "Gestión de eventos"
        ),
        AdminModuleSpec(
            id = "usuarios",
            title = "Usuarios",
            category = "Administración",
            endpointUrl = "${PictaConfig.BASE_V2}/usuario/",
            allowedRoles = listOf("Administrador"),
            description = "Administración de cuentas de usuario"
        ),
        AdminModuleSpec(
            id = "paises",
            title = "Países",
            category = "Administración",
            endpointUrl = "${PictaConfig.BASE_V1}/country_code/",
            allowedRoles = listOf("Administrador", "Webmaster"),
            description = "Códigos de país"
        ),
        AdminModuleSpec(
            id = "logs",
            title = "Logs",
            category = "Administración",
            endpointUrl = "${PictaConfig.BASE_V2}/registro_accion/",
            allowedRoles = listOf("Administrador"),
            description = "Auditoría y registro de acciones"
        ),
        AdminModuleSpec(
            id = "issues-report",
            title = "Issue Reports",
            category = "Administración",
            endpointUrl = "${PictaConfig.BASE_V3}/issuereport/",
            allowedRoles = listOf("Administrador"),
            description = "Reportes de incidencias"
        ),
        AdminModuleSpec(
            id = "security",
            title = "Seguridad",
            category = "Seguridad",
            endpointUrl = "${PictaConfig.BASE_V1}/grupo/",
            allowedRoles = listOf("Administrador"),
            description = "Grupos y permisos"
        ),
        AdminModuleSpec(
            id = "personas",
            title = "Personas",
            category = "Solicitudes y personas",
            endpointUrl = "${PictaConfig.BASE_V2}/persona/",
            allowedRoles = listOf("Administrador"),
            description = "Autores, directores e intérpretes"
        ),
        AdminModuleSpec(
            id = "sales",
            title = "Ventas",
            category = "Comercial",
            endpointUrl = "${PictaConfig.BASE_V2}/payment_item/",
            allowedRoles = listOf("Administrador", "Jefe de canal Ventas", "Economico"),
            description = "Ventas y pagos"
        ),
        AdminModuleSpec(
            id = "subscribe",
            title = "Suscripción",
            category = "Comercial",
            endpointUrl = "${PictaConfig.BASE_V3}/admin/plans/",
            allowedRoles = listOf("Administrador"),
            description = "Planes de suscripción y beneficios"
        ),
        AdminModuleSpec(
            id = "referidos",
            title = "Referidos",
            category = "Comercial",
            endpointUrl = "${PictaConfig.BASE_V3}/codigo_referido/",
            allowedRoles = listOf("Administrador", "Organizacion", "Economico"),
            description = "Códigos y estadísticas de referidos"
        )
    )

    fun visibleForUser(user: UserProfile?): List<AdminModuleSpec> {
        if (user == null) return emptyList()
        val roles = user.roleNames
        if (roles.isEmpty()) return emptyList()
        return allModules.filter { spec ->
            if ("Economico" in roles && spec.id !in setOf("sales", "sales-report", "referidos")) {
                false
            } else {
                user.hasAnyRole(spec.allowedRoles)
            }
        }
    }
}
