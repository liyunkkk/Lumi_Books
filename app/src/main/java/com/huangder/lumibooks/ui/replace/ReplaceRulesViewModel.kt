package com.huangder.lumibooks.ui.replace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.huangder.lumibooks.util.parser.PurifyEngine
import io.legado.app.data.appDb
import io.legado.app.data.entities.ReplaceRule
import io.legado.app.utils.GSON
import io.legado.app.utils.fromJsonArray
import io.legado.app.utils.fromJsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReplaceRulesViewModel : ViewModel() {

    val searchQuery = MutableStateFlow("")

    private val rawRules = appDb.replaceRuleDao.flowAll()

    val filteredRules: StateFlow<List<ReplaceRule>> = combine(rawRules, searchQuery) { list, query ->
        if (query.isBlank()) {
            list
        } else {
            val q = query.trim().lowercase()
            list.filter {
                it.name.lowercase().contains(q) ||
                it.pattern.lowercase().contains(q) ||
                (it.scope?.lowercase()?.contains(q) == true) ||
                (it.group?.lowercase()?.contains(q) == true)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun toggleRule(rule: ReplaceRule) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = rule.copy(isEnabled = !rule.isEnabled)
            appDb.replaceRuleDao.update(updated)
        }
    }

    fun saveRule(rule: ReplaceRule) {
        viewModelScope.launch(Dispatchers.IO) {
            appDb.replaceRuleDao.insert(rule)
        }
    }

    fun deleteRule(rule: ReplaceRule) {
        viewModelScope.launch(Dispatchers.IO) {
            appDb.replaceRuleDao.delete(rule)
        }
    }

    fun loadPresets() {
        viewModelScope.launch(Dispatchers.IO) {
            val existingIds = appDb.replaceRuleDao.all().map { it.id }.toSet()
            val missing = PurifyEngine.getPresetRules().filter { it.id !in existingIds }
            if (missing.isNotEmpty()) appDb.replaceRuleDao.insert(*missing.toTypedArray())
        }
    }

    suspend fun importRulesJson(json: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = json.trim()
            val importedList = if (trimmed.startsWith("[")) {
                GSON.fromJsonArray<ReplaceRule>(trimmed).getOrThrow()
            } else {
                listOf(GSON.fromJsonObject<ReplaceRule>(trimmed).getOrThrow())
            }
            require(importedList.isNotEmpty()) { "未解析到净化规则" }
            require(importedList.all { it.isValid() }) { "含无效净化规则，未导入任何规则" }
            // Imported IDs belong to another database; never overwrite an existing local rule.
            val existing = appDb.replaceRuleDao.all()
            fun key(rule: ReplaceRule) = listOf(
                rule.name, rule.pattern, rule.replacement, rule.scope.orEmpty(),
                rule.excludeScope.orEmpty(), rule.isRegex.toString(),
                rule.scopeTitle.toString(), rule.scopeContent.toString()
            )
            val seen = existing.map(::key).toMutableSet()
            val validRules = importedList.filter { seen.add(key(it)) }.map { it.copy(id = 0L) }
            if (validRules.isNotEmpty()) appDb.replaceRuleDao.insert(*validRules.toTypedArray())
            validRules.size
        }
    }

    suspend fun exportRulesJson(): String = withContext(Dispatchers.IO) {
        val all = appDb.replaceRuleDao.all()
        GSON.toJson(all)
    }
}
