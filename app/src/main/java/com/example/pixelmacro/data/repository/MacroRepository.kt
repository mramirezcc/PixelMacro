package com.example.pixelmacro.data.repository

import android.content.Context
import android.util.Log
import com.example.pixelmacro.data.json.MacroJsonCodec
import com.example.pixelmacro.domain.model.Macro
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Repositorio local de macros persistidas en formato JSON dentro de filesDir/macros.
 */
object MacroRepository {

    private const val TAG = "MacroRepository"
    private const val MACROS_DIR = "macros"
    private const val PREFS_NAME = "pixelmacro_prefs"
    private const val KEY_ACTIVE_MACRO_ID = "active_macro_id"

    private val lock = Any()
    private var initialized = false

    private val _macros = MutableStateFlow<List<Macro>>(emptyList())
    val macros: StateFlow<List<Macro>> = _macros.asStateFlow()

    private val _activeMacroId = MutableStateFlow<String?>(null)
    val activeMacroId: StateFlow<String?> = _activeMacroId.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (initialized) return
            val appContext = context.applicationContext
            val dir = macrosDir(appContext)
            val loaded = dir.listFiles { file -> file.isFile && file.extension == "json" }
                ?.sortedBy { it.lastModified() }
                ?.mapNotNull { file ->
                    try {
                        MacroJsonCodec.decodeAndValidate(file.readText()).getOrElse { err ->
                            Log.w(TAG, "Archivo de macro omitido (${file.name}): ${err.message}")
                            null
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Error leyendo ${file.name}: ${e.message}")
                        null
                    }
                }
                ?: emptyList()

            _macros.value = loaded

            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedActive = prefs.getString(KEY_ACTIVE_MACRO_ID, null)
            val validActive = savedActive?.takeIf { id -> loaded.any { it.id == id } }
                ?: loaded.firstOrNull()?.id

            _activeMacroId.value = validActive
            if (validActive != savedActive) {
                prefs.edit().putString(KEY_ACTIVE_MACRO_ID, validActive).apply()
            }
            initialized = true
        }
    }

    fun getAll(): List<Macro> = _macros.value

    fun getById(id: String): Macro? = _macros.value.firstOrNull { it.id == id }

    fun getActiveMacro(): Macro? {
        val activeId = _activeMacroId.value ?: return _macros.value.firstOrNull()
        return _macros.value.firstOrNull { it.id == activeId } ?: _macros.value.firstOrNull()
    }

    fun setActiveMacro(context: Context, id: String?) {
        init(context)
        synchronized(lock) {
            val validId = id?.takeIf { target -> _macros.value.any { it.id == target } }
            _activeMacroId.value = validId
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ACTIVE_MACRO_ID, validId)
                .apply()
        }
    }

    fun saveMacro(context: Context, macro: Macro) {
        init(context)
        synchronized(lock) {
            val appContext = context.applicationContext
            val file = macroFile(appContext, macro.id)
            file.writeText(MacroJsonCodec.encode(macro))

            val current = _macros.value.toMutableList()
            val idx = current.indexOfFirst { it.id == macro.id }
            if (idx >= 0) {
                current[idx] = macro
            } else {
                current.add(macro)
            }
            _macros.value = current

            if (_activeMacroId.value == null) {
                setActiveMacro(appContext, macro.id)
            }
        }
    }

    fun duplicateMacro(context: Context, id: String): Macro? {
        init(context)
        val original = getById(id) ?: return null
        val copy = original.copy(
            id = Macro.newId("macro"),
            name = "${original.name} (Copia)"
        )
        saveMacro(context, copy)
        return copy
    }

    fun deleteMacro(context: Context, id: String) {
        init(context)
        synchronized(lock) {
            val appContext = context.applicationContext
            macroFile(appContext, id).delete()
            val updated = _macros.value.filterNot { it.id == id }
            _macros.value = updated

            if (_activeMacroId.value == id) {
                setActiveMacro(appContext, updated.firstOrNull()?.id)
            }
        }
    }

    fun importFromJson(context: Context, rawJson: String): Result<Macro> {
        init(context)
        return MacroJsonCodec.decodeAndValidate(rawJson).map { parsed ->
            val uniqueMacro = if (_macros.value.any { it.id == parsed.id }) {
                parsed.copy(
                    id = Macro.newId("macro"),
                    name = "${parsed.name} (Importada)"
                )
            } else {
                parsed
            }
            saveMacro(context, uniqueMacro)
            uniqueMacro
        }
    }

    fun exportToJson(macro: Macro): String = MacroJsonCodec.encode(macro)

    private fun macrosDir(context: Context): File =
        File(context.filesDir, MACROS_DIR).apply {
            if (!exists()) mkdirs()
        }

    private fun macroFile(context: Context, id: String): File {
        val safeName = id.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(macrosDir(context), "$safeName.json")
    }
}
