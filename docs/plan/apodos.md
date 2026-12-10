# Apodos (nombre visible) - Zian Manager

Decision de Ian (decisiones.md): apodos 3-16 caracteres (letras, numeros, guion bajo), sin duplicados, filtro basico, cambio solo por admin; se ven en tab, chat y sobre la cabeza; el nombre real en GTS, Top, streamer, raids y registros. Ligado al UUID. Sin plugins; puente opcional a Bukkit solo en Youer.

- [x] 1. Modelo y reglas: NickRules, NickStore (indice en memoria, version 1), nick-filter.json (version 1)
- [x] 2. Guardado seguro: escritura atomica, copias rotadas (10) en config/zianmanager/config-backups/, deshacer, registro JSONL, falla cerrado
- [x] 3. Mostrar el apodo: NameFormat, TabListNameFormat, refresco al cambiar, puente Bukkit por reflexion
- [x] 4. Comandos admin: /zianmanager apodo poner|quitar|ver|deshacer (permiso zianmanager.admin.nick), [ZIAN-AUDIT]
- [x] 5. GUI de admin: seccion Apodos (lista paginada con buscador, poner, quitar, deshacer, filtro)
- [x] 6. Pruebas unitarias
