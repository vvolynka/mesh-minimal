package ru.mesh.minimal.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "mesh_session")

data class StoredSession(
    val token: String,
    val isDemo: Boolean,
    val parentName: String,
    val children: List<Child>,
    val selectedChildId: Long,
    val cookiesSchool: String = "",
    val cookiesUchebnik: String = "",
)

class SessionStore(private val context: Context) {

    suspend fun read(): StoredSession {
        val prefs = context.dataStore.data.first()
        return StoredSession(
            token = prefs[TOKEN].orEmpty(),
            isDemo = prefs[DEMO] ?: false,
            parentName = prefs[PARENT].orEmpty(),
            children = decodeChildren(prefs[CHILDREN].orEmpty()),
            selectedChildId = prefs[SELECTED_CHILD] ?: 0L,
            cookiesSchool = prefs[COOKIES_SCHOOL].orEmpty(),
            cookiesUchebnik = prefs[COOKIES_UCHEBNIK].orEmpty(),
        )
    }

    suspend fun save(
        token: String,
        isDemo: Boolean,
        parentName: String,
        children: List<Child>,
        selectedChildId: Long,
        cookiesSchool: String? = null,
        cookiesUchebnik: String? = null,
    ) {
        context.dataStore.edit { prefs ->
            prefs[TOKEN] = token
            prefs[DEMO] = isDemo
            prefs[PARENT] = parentName
            prefs[CHILDREN] = encodeChildren(children)
            prefs[SELECTED_CHILD] = selectedChildId
            if (cookiesSchool != null) prefs[COOKIES_SCHOOL] = cookiesSchool
            if (cookiesUchebnik != null) prefs[COOKIES_UCHEBNIK] = cookiesUchebnik
        }
    }

    suspend fun saveCookies(school: String, uchebnik: String) {
        context.dataStore.edit { prefs ->
            if (school.isNotBlank()) prefs[COOKIES_SCHOOL] = school
            if (uchebnik.isNotBlank()) prefs[COOKIES_UCHEBNIK] = uchebnik
        }
    }

    suspend fun selectChild(id: Long) {
        context.dataStore.edit { it[SELECTED_CHILD] = id }
    }

    suspend fun clear() {
        context.dataStore.edit { it.clear() }
    }

    private fun encodeChildren(children: List<Child>): String {
        val array = JSONArray()
        children.forEach { child ->
            array.put(
                JSONObject()
                    .put("id", child.id)
                    .put("personId", child.personId)
                    .put("name", child.name)
                    .put("firstName", child.firstName)
                    .put("className", child.className)
                    .put("schoolName", child.schoolName)
            )
        }
        return array.toString()
    }

    private fun decodeChildren(raw: String): List<Child> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    add(
                        Child(
                            id = item.optLong("id"),
                            personId = item.optString("personId"),
                            name = item.optString("name"),
                            firstName = item.optString("firstName"),
                            className = item.optString("className"),
                            schoolName = item.optString("schoolName"),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private companion object {
        val TOKEN = stringPreferencesKey("token")
        val DEMO = booleanPreferencesKey("demo")
        val PARENT = stringPreferencesKey("parent")
        val CHILDREN = stringPreferencesKey("children")
        val SELECTED_CHILD = longPreferencesKey("selected_child")
        val COOKIES_SCHOOL = stringPreferencesKey("cookies_school")
        val COOKIES_UCHEBNIK = stringPreferencesKey("cookies_uchebnik")
    }
}
