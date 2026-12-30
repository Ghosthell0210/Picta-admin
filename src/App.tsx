import { useMemo, useState } from 'react';
import {
  CloudUpload,
  FolderGit2,
  PlayCircle,
  Search,
  ShieldCheck,
  Smartphone,
  Terminal,
} from 'lucide-react';
import { PICTA_MODULES, filterPictaModules } from './data/pictaModules';

const CATEGORIES = [
  'Todas',
  'General',
  'Canales y contenido',
  'Interacciones',
  'Solicitudes y personas',
  'Administración',
];

export default function App() {
  const [selectedCategory, setSelectedCategory] = useState('Todas');
  const [query, setQuery] = useState('');

  const filteredModules = useMemo(
    () => filterPictaModules(PICTA_MODULES, selectedCategory, query),
    [selectedCategory, query]
  );

  return (
    <div className="min-h-screen bg-[#05071F] text-slate-100">
      <header className="border-b border-white/10 bg-[#0B0F2E]">
        <div className="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-4 px-6 py-5">
          <div className="flex items-center gap-3">
            <PlayCircle className="h-8 w-8 text-orange-500" />
            <div>
              <h1 className="text-xl font-bold tracking-tight text-white">
                Picta Admin Studio APK
              </h1>
              <p className="text-sm text-slate-400">
                Proyecto nativo Android (Kotlin + Jetpack Compose · minSdk 26)
              </p>
            </div>
          </div>
          <span className="rounded-lg border border-orange-500/30 bg-orange-500/10 px-3 py-1.5 text-xs font-semibold text-orange-300">
            Compilación lista en GitHub Actions
          </span>
        </div>
      </header>

      <main className="mx-auto max-w-5xl space-y-8 px-6 py-8">
        <section className="grid gap-4 md:grid-cols-3">
          <article className="rounded-2xl border border-white/10 bg-[#13183D] p-5">
            <Smartphone className="mb-3 h-6 w-6 text-orange-400" />
            <h2 className="font-semibold text-white">Cliente directo a la API</h2>
            <p className="mt-1.5 text-sm text-slate-300">
              Conecta directo desde OkHttp a{' '}
              <code className="text-orange-300">api.picta.cu</code> y{' '}
              <code className="text-orange-300">s3.picta.cu</code>, evitando fallos de CORS y
              suspensiones de pestaña.
            </p>
          </article>

          <article className="rounded-2xl border border-white/10 bg-[#13183D] p-5">
            <CloudUpload className="mb-3 h-6 w-6 text-amber-400" />
            <h2 className="font-semibold text-white">Subidas con WorkManager</h2>
            <p className="mt-1.5 text-sm text-slate-300">
              Flujo completo en segundo plano: credenciales MinIO, subida por streaming con
              progreso en notificación, validación, reintentos en HTTP 500 y conversión Nomad.
            </p>
          </article>

          <article className="rounded-2xl border border-white/10 bg-[#13183D] p-5">
            <ShieldCheck className="mb-3 h-6 w-6 text-emerald-400" />
            <h2 className="font-semibold text-white">Sesión cifrada y roles</h2>
            <p className="mt-1.5 text-sm text-slate-300">
              Token OAuth2 guardado en{' '}
              <code className="text-emerald-300">EncryptedSharedPreferences</code> y acceso
              dinámico a todos los módulos según tus roles en Picta.
            </p>
          </article>
        </section>

        <section className="rounded-2xl border border-white/10 bg-[#0B0F2E] p-6">
          <div className="flex items-center gap-2 text-white">
            <FolderGit2 className="h-5 w-5 text-orange-400" />
            <h2 className="text-lg font-bold">Cómo generar el APK en GitHub</h2>
          </div>
          <ol className="mt-4 list-decimal space-y-2 pl-5 text-sm text-slate-300">
            <li>
              Sube este repositorio a GitHub. El proyecto Android nativo está en{' '}
              <code className="text-orange-300">android/</code> y el workflow en{' '}
              <code className="text-orange-300">.github/workflows/build-apk.yml</code>.
            </li>
            <li>
              En GitHub abre <strong>Actions → Build Picta Admin Studio APK</strong> (corre
              automáticamente en cada push a <code className="text-orange-300">main</code>).
            </li>
            <li>
              Descarga el artefacto{' '}
              <code className="text-orange-300">picta-admin-studio-debug-apk</code> listo para
              instalar en Android 8.0+ (API 26 o superior).
            </li>
          </ol>
          <div className="mt-4 flex items-center gap-2 rounded-xl border border-white/10 bg-[#05071F] px-4 py-3 text-xs text-slate-300">
            <Terminal className="h-4 w-4 shrink-0 text-amber-400" />
            <code>
              gradle testDebugUnitTest assembleDebug --no-daemon (working-directory: android)
            </code>
          </div>
        </section>

        <section className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 className="text-lg font-bold text-white">
              Módulos de Picta API integrados ({filteredModules.length})
            </h2>
            <label className="relative flex items-center">
              <Search className="pointer-events-none absolute left-3 h-4 w-4 text-slate-400" />
              <input
                type="search"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Filtrar módulo o endpoint..."
                aria-label="Filtrar módulo o endpoint"
                className="rounded-xl border border-white/15 bg-[#13183D] py-2 pr-4 pl-9 text-sm text-white placeholder:text-slate-400 focus:border-orange-500 focus:outline-none"
              />
            </label>
          </div>

          <div className="flex flex-wrap gap-2" role="tablist" aria-label="Categorías de módulos">
            {CATEGORIES.map((category) => {
              const active = selectedCategory === category;
              return (
                <button
                  key={category}
                  type="button"
                  role="tab"
                  aria-selected={active}
                  onClick={() => setSelectedCategory(category)}
                  className={`rounded-lg px-3 py-1.5 text-xs font-medium transition-colors ${
                    active
                      ? 'bg-orange-500 text-white'
                      : 'border border-white/10 bg-[#13183D] text-slate-300 hover:border-orange-500/40'
                  }`}
                >
                  {category}
                </button>
              );
            })}
          </div>

          <div className="grid gap-3 md:grid-cols-2">
            {filteredModules.map((mod) => (
              <article
                key={mod.id}
                className="rounded-xl border border-white/10 bg-[#13183D] p-4"
              >
                <div className="flex items-start justify-between gap-2">
                  <h3 className="font-semibold text-white">{mod.title}</h3>
                  <span className="rounded bg-white/10 px-2 py-0.5 text-[11px] text-slate-300">
                    {mod.category}
                  </span>
                </div>
                <p className="mt-1.5 text-xs text-slate-300">{mod.summary}</p>
                <p className="mt-2 font-mono text-[11px] text-orange-300">{mod.endpoint}</p>
              </article>
            ))}
            {filteredModules.length === 0 && (
              <p className="col-span-full rounded-xl border border-white/10 bg-[#13183D] p-6 text-center text-sm text-slate-400">
                No hay módulos que coincidan con tu búsqueda.
              </p>
            )}
          </div>
        </section>
      </main>
    </div>
  );
}
