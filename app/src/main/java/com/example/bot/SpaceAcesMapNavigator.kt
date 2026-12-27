package com.example.bot

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.ArrayDeque
import java.util.Locale
import kotlin.math.hypot

@Immutable
data class MapPortalEdge(
    val from: String,
    val to: String,
    val minimapU: Float,
    val minimapV: Float,
)

@Immutable
data class LearnedPortalRoute(
    val fromMap: String,
    val toMap: String,
    val minimapU: Float,
    val minimapV: Float,
    val hits: Int = 1,
    val updatedAtMs: Long = 0L,
) {
    companion object {
        fun encodeList(routes: List<LearnedPortalRoute>): String {
            val arr = JSONArray()
            for (r in routes) {
                arr.put(
                    JSONObject().apply {
                        put("from", r.fromMap)
                        put("to", r.toMap)
                        put("u", r.minimapU.coerceIn(0.05f, 0.95f).toDouble())
                        put("v", r.minimapV.coerceIn(0.05f, 0.95f).toDouble())
                        put("hits", r.hits.coerceAtLeast(1))
                        put("ts", r.updatedAtMs)
                    }
                )
            }
            return arr.toString()
        }

        fun decodeList(raw: String?): List<LearnedPortalRoute> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val from = SpaceAcesMapNavigator.normalizeMapCode(obj.optString("from")) ?: continue
                        val to = SpaceAcesMapNavigator.normalizeMapCode(obj.optString("to")) ?: continue
                        if (from.equals(to, ignoreCase = true)) continue
                        val u = obj.optDouble("u", 0.5).toFloat().coerceIn(0.05f, 0.95f)
                        val v = obj.optDouble("v", 0.5).toFloat().coerceIn(0.05f, 0.95f)
                        val hits = obj.optInt("hits", 1).coerceAtLeast(1)
                        val ts = obj.optLong("ts", 0L)
                        add(LearnedPortalRoute(from, to, u, v, hits, ts))
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

@Immutable
data class MapRoutePlan(
    val currentMap: String?,
    val resolvedTargetMap: String,
    val path: List<String>,
    val nextHopMap: String,
    val expectedMinimapU: Float?,
    val expectedMinimapV: Float?,
    val isAtTarget: Boolean,
    val summary: String,
    val usedLearnedRoute: Boolean = false,
)

/**
 * Space Aces Universe Map Graph & Multi-Hop Portal Route Solver.
 *
 * Models Space Aces faction progressions (MIS = M-1..M-8, EUF = E-1..E-8, VIN = V-1..V-8),
 * central PvP/resource Battle Maps (B-1..B-4), and Ace Gate, including learned portal coordinates
 * recorded from actual map transitions so subsequent jumps fly straight to the remembered gate.
 */
object SpaceAcesMapNavigator {

    private val portalEdges: List<MapPortalEdge> = buildList {
        // MIS (Mars) faction maps: M-1..M-8
        add(MapPortalEdge("M-1", "M-2", 0.84f, 0.22f))
        add(MapPortalEdge("M-1", "Ace Gate", 0.20f, 0.82f))
        add(MapPortalEdge("Ace Gate", "M-1", 0.50f, 0.50f))

        add(MapPortalEdge("M-2", "M-1", 0.16f, 0.82f))
        add(MapPortalEdge("M-2", "M-3", 0.84f, 0.22f))
        add(MapPortalEdge("M-2", "M-4", 0.84f, 0.80f))
        add(MapPortalEdge("M-2", "B-1", 0.18f, 0.20f))

        add(MapPortalEdge("M-3", "M-2", 0.16f, 0.82f))
        add(MapPortalEdge("M-3", "M-4", 0.84f, 0.24f))
        add(MapPortalEdge("M-3", "B-2", 0.18f, 0.20f))

        add(MapPortalEdge("M-4", "M-2", 0.16f, 0.22f))
        add(MapPortalEdge("M-4", "M-3", 0.16f, 0.82f))
        add(MapPortalEdge("M-4", "B-1", 0.84f, 0.24f))
        add(MapPortalEdge("M-4", "B-3", 0.84f, 0.80f))
        add(MapPortalEdge("M-4", "M-5", 0.50f, 0.16f))

        add(MapPortalEdge("M-5", "M-4", 0.18f, 0.82f))
        add(MapPortalEdge("M-5", "M-6", 0.84f, 0.22f))
        add(MapPortalEdge("M-5", "B-4", 0.84f, 0.80f))

        add(MapPortalEdge("M-6", "M-5", 0.18f, 0.82f))
        add(MapPortalEdge("M-6", "M-7", 0.84f, 0.22f))
        add(MapPortalEdge("M-7", "M-6", 0.18f, 0.82f))
        add(MapPortalEdge("M-7", "M-8", 0.84f, 0.22f))
        add(MapPortalEdge("M-8", "M-7", 0.18f, 0.82f))

        // EUF (Earth) faction maps: E-1..E-8
        add(MapPortalEdge("E-1", "E-2", 0.18f, 0.22f))
        add(MapPortalEdge("E-1", "Ace Gate", 0.82f, 0.82f))
        add(MapPortalEdge("Ace Gate", "E-1", 0.82f, 0.20f))

        add(MapPortalEdge("E-2", "E-1", 0.82f, 0.82f))
        add(MapPortalEdge("E-2", "E-3", 0.18f, 0.22f))
        add(MapPortalEdge("E-2", "E-4", 0.18f, 0.80f))
        add(MapPortalEdge("E-2", "B-1", 0.82f, 0.20f))

        add(MapPortalEdge("E-3", "E-2", 0.82f, 0.82f))
        add(MapPortalEdge("E-3", "E-4", 0.18f, 0.24f))
        add(MapPortalEdge("E-3", "B-2", 0.82f, 0.20f))

        add(MapPortalEdge("E-4", "E-2", 0.82f, 0.22f))
        add(MapPortalEdge("E-4", "E-3", 0.82f, 0.82f))
        add(MapPortalEdge("E-4", "B-1", 0.18f, 0.24f))
        add(MapPortalEdge("E-4", "B-3", 0.18f, 0.80f))
        add(MapPortalEdge("E-4", "E-5", 0.50f, 0.16f))

        add(MapPortalEdge("E-5", "E-4", 0.82f, 0.82f))
        add(MapPortalEdge("E-5", "E-6", 0.18f, 0.22f))
        add(MapPortalEdge("E-5", "B-4", 0.18f, 0.80f))
        add(MapPortalEdge("E-6", "E-5", 0.82f, 0.82f))
        add(MapPortalEdge("E-6", "E-7", 0.18f, 0.22f))
        add(MapPortalEdge("E-7", "E-6", 0.82f, 0.82f))
        add(MapPortalEdge("E-7", "E-8", 0.18f, 0.22f))
        add(MapPortalEdge("E-8", "E-7", 0.82f, 0.82f))

        // VIN (Venus) faction maps: V-1..V-8
        add(MapPortalEdge("V-1", "V-2", 0.82f, 0.80f))
        add(MapPortalEdge("V-1", "Ace Gate", 0.82f, 0.20f))
        add(MapPortalEdge("Ace Gate", "V-1", 0.82f, 0.82f))

        add(MapPortalEdge("V-2", "V-1", 0.18f, 0.22f))
        add(MapPortalEdge("V-2", "V-3", 0.82f, 0.80f))
        add(MapPortalEdge("V-2", "V-4", 0.18f, 0.80f))
        add(MapPortalEdge("V-2", "B-2", 0.82f, 0.22f))

        add(MapPortalEdge("V-3", "V-2", 0.18f, 0.22f))
        add(MapPortalEdge("V-3", "V-4", 0.82f, 0.80f))
        add(MapPortalEdge("V-3", "B-3", 0.82f, 0.22f))

        add(MapPortalEdge("V-4", "V-2", 0.82f, 0.22f))
        add(MapPortalEdge("V-4", "V-3", 0.18f, 0.22f))
        add(MapPortalEdge("V-4", "B-1", 0.82f, 0.80f))
        add(MapPortalEdge("V-4", "B-3", 0.18f, 0.80f))
        add(MapPortalEdge("V-4", "V-5", 0.50f, 0.84f))

        add(MapPortalEdge("V-5", "V-4", 0.18f, 0.22f))
        add(MapPortalEdge("V-5", "V-6", 0.82f, 0.80f))
        add(MapPortalEdge("V-5", "B-4", 0.82f, 0.22f))
        add(MapPortalEdge("V-6", "V-5", 0.18f, 0.22f))
        add(MapPortalEdge("V-6", "V-7", 0.82f, 0.80f))
        add(MapPortalEdge("V-7", "V-6", 0.18f, 0.22f))
        add(MapPortalEdge("V-7", "V-8", 0.82f, 0.80f))
        add(MapPortalEdge("V-8", "V-7", 0.18f, 0.22f))

        // Central Battle Maps (B-1..B-4): connect all 3 factions & inner battle sectors
        add(MapPortalEdge("B-1", "M-2", 0.18f, 0.22f))
        add(MapPortalEdge("B-1", "M-4", 0.18f, 0.80f))
        add(MapPortalEdge("B-1", "E-2", 0.82f, 0.22f))
        add(MapPortalEdge("B-1", "E-4", 0.82f, 0.80f))
        add(MapPortalEdge("B-1", "V-4", 0.50f, 0.82f))
        add(MapPortalEdge("B-1", "B-2", 0.82f, 0.50f))
        add(MapPortalEdge("B-1", "B-4", 0.50f, 0.20f))

        add(MapPortalEdge("B-2", "M-3", 0.18f, 0.22f))
        add(MapPortalEdge("B-2", "E-3", 0.82f, 0.22f))
        add(MapPortalEdge("B-2", "V-2", 0.82f, 0.80f))
        add(MapPortalEdge("B-2", "B-1", 0.18f, 0.50f))
        add(MapPortalEdge("B-2", "B-3", 0.82f, 0.50f))
        add(MapPortalEdge("B-2", "B-4", 0.50f, 0.20f))

        add(MapPortalEdge("B-3", "M-4", 0.18f, 0.80f))
        add(MapPortalEdge("B-3", "E-4", 0.82f, 0.80f))
        add(MapPortalEdge("B-3", "V-3", 0.50f, 0.20f))
        add(MapPortalEdge("B-3", "V-4", 0.50f, 0.82f))
        add(MapPortalEdge("B-3", "B-2", 0.18f, 0.50f))
        add(MapPortalEdge("B-3", "B-4", 0.82f, 0.24f))

        add(MapPortalEdge("B-4", "B-1", 0.18f, 0.22f))
        add(MapPortalEdge("B-4", "B-2", 0.50f, 0.82f))
        add(MapPortalEdge("B-4", "B-3", 0.82f, 0.22f))
        add(MapPortalEdge("B-4", "M-5", 0.18f, 0.80f))
        add(MapPortalEdge("B-4", "E-5", 0.82f, 0.80f))
        add(MapPortalEdge("B-4", "V-5", 0.50f, 0.20f))
    }

    private val adjacency: Map<String, List<MapPortalEdge>> = portalEdges.groupBy { it.from }

    private val learnedLock = Any()
    private val learnedRoutesMap = LinkedHashMap<String, LearnedPortalRoute>()

    private fun edgeKey(from: String, to: String): String =
        "${from.uppercase(Locale.ROOT)}->${to.uppercase(Locale.ROOT)}"

    fun setLearnedRoutes(routes: List<LearnedPortalRoute>) {
        synchronized(learnedLock) {
            learnedRoutesMap.clear()
            for (r in routes) {
                val from = normalizeMapCode(r.fromMap) ?: continue
                val to = normalizeMapCode(r.toMap) ?: continue
                if (from.equals(to, ignoreCase = true)) continue
                learnedRoutesMap[edgeKey(from, to)] = r.copy(
                    fromMap = from,
                    toMap = to,
                    minimapU = r.minimapU.coerceIn(0.05f, 0.95f),
                    minimapV = r.minimapV.coerceIn(0.05f, 0.95f),
                )
            }
        }
    }

    fun getLearnedRoutes(): List<LearnedPortalRoute> = synchronized(learnedLock) {
        learnedRoutesMap.values.sortedByDescending { it.updatedAtMs }
    }

    fun clearLearnedRoutes() {
        synchronized(learnedLock) {
            learnedRoutesMap.clear()
        }
    }

    /**
     * Records or refines a remembered portal coordinate on [fromMap] leading to [toMap].
     * Returns the updated list when accepted, or null if input maps are missing or identical.
     */
    fun recordLearnedPortal(
        fromMap: String?,
        toMap: String?,
        minimapU: Float,
        minimapV: Float,
        nowMs: Long = System.currentTimeMillis(),
    ): List<LearnedPortalRoute>? {
        val normFrom = normalizeMapCode(fromMap) ?: return null
        val normTo = normalizeMapCode(toMap) ?: return null
        if (normFrom.equals(normTo, ignoreCase = true)) return null
        val clampedU = minimapU.coerceIn(0.06f, 0.94f)
        val clampedV = minimapV.coerceIn(0.06f, 0.94f)
        synchronized(learnedLock) {
            val key = edgeKey(normFrom, normTo)
            val prev = learnedRoutesMap[key]
            val updated = if (prev != null) {
                val nextHits = prev.hits + 1
                LearnedPortalRoute(
                    fromMap = normFrom,
                    toMap = normTo,
                    minimapU = (prev.minimapU * 0.65f + clampedU * 0.35f).coerceIn(0.06f, 0.94f),
                    minimapV = (prev.minimapV * 0.65f + clampedV * 0.35f).coerceIn(0.06f, 0.94f),
                    hits = nextHits,
                    updatedAtMs = nowMs,
                )
            } else {
                LearnedPortalRoute(
                    fromMap = normFrom,
                    toMap = normTo,
                    minimapU = clampedU,
                    minimapV = clampedV,
                    hits = 1,
                    updatedAtMs = nowMs,
                )
            }
            learnedRoutesMap[key] = updated
            return learnedRoutesMap.values.sortedByDescending { it.updatedAtMs }
        }
    }

    private fun findLearnedEdge(from: String, to: String): LearnedPortalRoute? = synchronized(learnedLock) {
        learnedRoutesMap[edgeKey(from, to)]
    }

    private val cornerSweepPattern: List<Pair<Float, Float>> = listOf(
        0.84f to 0.22f, // top-right
        0.84f to 0.80f, // bottom-right
        0.18f to 0.80f, // bottom-left
        0.18f to 0.22f, // top-left
    )

    fun normalizeMapCode(raw: String?): String? {
        val cleaned = raw?.trim()?.uppercase(Locale.ROOT)?.replace(Regex("\\s+"), " ")
            ?: return null
        if (cleaned.isBlank()) return null
        return when {
            cleaned == "ACE GATE" || cleaned == "ACEGATE" -> "Ace Gate"
            cleaned.matches(Regex("1-[1-8]")) -> "M-${cleaned.substringAfter('-')}"
            cleaned.matches(Regex("2-[1-8]")) -> "E-${cleaned.substringAfter('-')}"
            cleaned.matches(Regex("3-[1-8]")) -> "V-${cleaned.substringAfter('-')}"
            cleaned.matches(Regex("4-[1-4]")) -> "B-${cleaned.substringAfter('-')}"
            else -> cleaned
        }
    }

    fun resolveTargetForCurrentFaction(currentMap: String?, targetMap: String): String {
        val normTarget = normalizeMapCode(targetMap) ?: targetMap.trim()
        val normCurrent = normalizeMapCode(currentMap)
        if (normTarget.startsWith("X-", ignoreCase = true)) {
            val suffix = normTarget.substringAfter('-')
            val factionPrefix = when {
                normCurrent?.startsWith("E-") == true -> "E"
                normCurrent?.startsWith("V-") == true -> "V"
                else -> "M"
            }
            return "$factionPrefix-$suffix"
        }
        return normTarget
    }

    fun computeRoute(currentMapName: String?, targetMapLabel: String): MapRoutePlan {
        val normCurrent = normalizeMapCode(currentMapName)
        val resolvedTarget = resolveTargetForCurrentFaction(normCurrent, targetMapLabel)
        if (resolvedTarget.isBlank()) {
            return MapRoutePlan(
                currentMap = normCurrent,
                resolvedTargetMap = "",
                path = emptyList(),
                nextHopMap = "",
                expectedMinimapU = null,
                expectedMinimapV = null,
                isAtTarget = true,
                summary = "Hedef harita seçilmedi",
            )
        }

        if (normCurrent != null && normCurrent.equals(resolvedTarget, ignoreCase = true)) {
            return MapRoutePlan(
                currentMap = normCurrent,
                resolvedTargetMap = resolvedTarget,
                path = listOf(normCurrent),
                nextHopMap = resolvedTarget,
                expectedMinimapU = null,
                expectedMinimapV = null,
                isAtTarget = true,
                summary = "$normCurrent (Hedefe ulaşıldı)",
            )
        }

        if (normCurrent == null) {
            return MapRoutePlan(
                currentMap = null,
                resolvedTargetMap = resolvedTarget,
                path = listOf(resolvedTarget),
                nextHopMap = resolvedTarget,
                expectedMinimapU = null,
                expectedMinimapV = null,
                isAtTarget = false,
                summary = "? → $resolvedTarget",
            )
        }

        val path = findShortestPath(normCurrent, resolvedTarget)
        val nextHop = if (path.size >= 2) path[1] else resolvedTarget
        val learnedEdge = findLearnedEdge(normCurrent, nextHop)
        val staticEdge = adjacency[normCurrent]?.firstOrNull { it.to.equals(nextHop, ignoreCase = true) }
        val baseSummary = if (path.size >= 2) path.joinToString(" → ") else "$normCurrent → $resolvedTarget"
        val summary = if (learnedEdge != null) "$baseSummary ★" else baseSummary

        return MapRoutePlan(
            currentMap = normCurrent,
            resolvedTargetMap = resolvedTarget,
            path = path,
            nextHopMap = nextHop,
            expectedMinimapU = learnedEdge?.minimapU ?: staticEdge?.minimapU,
            expectedMinimapV = learnedEdge?.minimapV ?: staticEdge?.minimapV,
            isAtTarget = false,
            summary = summary,
            usedLearnedRoute = learnedEdge != null,
        )
    }

    fun findShortestPath(start: String, goal: String): List<String> {
        val normStart = normalizeMapCode(start) ?: return listOf(goal)
        val normGoal = normalizeMapCode(goal) ?: return listOf(normStart, goal)
        if (normStart.equals(normGoal, ignoreCase = true)) return listOf(normStart)

        val learnedByFrom = synchronized(learnedLock) {
            learnedRoutesMap.values.groupBy { it.fromMap.uppercase(Locale.ROOT) }
        }

        val queue = ArrayDeque<List<String>>()
        val visited = HashSet<String>()
        queue.add(listOf(normStart))
        visited.add(normStart.uppercase(Locale.ROOT))

        while (queue.isNotEmpty()) {
            val currentPath = queue.removeFirst()
            val last = currentPath.last()
            val staticNeighbors = adjacency[last].orEmpty().map { it.to }
            val learnedNeighbors = learnedByFrom[last.uppercase(Locale.ROOT)].orEmpty().map { it.toMap }
            // Check learned edges first so newly discovered shortcuts are preferred
            val combined = (learnedNeighbors + staticNeighbors).distinct()
            for (nextMap in combined) {
                val key = nextMap.uppercase(Locale.ROOT)
                if (key == normGoal.uppercase(Locale.ROOT)) {
                    return currentPath + nextMap
                }
                if (visited.add(key)) {
                    queue.add(currentPath + nextMap)
                }
            }
        }
        return listOf(normStart, normGoal)
    }

    fun pickBestMinimapPortal(
        minimapPortals: List<PortalDetection>,
        route: MapRoutePlan,
        preferredEdgeIndex: Int = 0,
    ): PortalDetection? {
        if (minimapPortals.isEmpty()) return null
        val expU = route.expectedMinimapU
        val expV = route.expectedMinimapV
        if (expU != null && expV != null) {
            return minimapPortals.minByOrNull { blip ->
                val u = blip.minimapU ?: 0.5f
                val v = blip.minimapV ?: 0.5f
                hypot((u - expU).toDouble(), (v - expV).toDouble())
            }
        }
        return minimapPortals[preferredEdgeIndex % minimapPortals.size]
    }

    fun fallbackCornerMinimapTarget(route: MapRoutePlan, sweepIndex: Int): Pair<Float, Float> {
        val expU = route.expectedMinimapU
        val expV = route.expectedMinimapV
        if (expU != null && expV != null && (route.usedLearnedRoute || sweepIndex % 2 == 0)) {
            return expU to expV
        }
        return cornerSweepPattern[sweepIndex % cornerSweepPattern.size]
    }

    fun selectableMapDestinations(currentMapName: String?): List<String> {
        val normCurrent = normalizeMapCode(currentMapName)
        val faction = when {
            normCurrent?.startsWith("E-") == true -> "E"
            normCurrent?.startsWith("V-") == true -> "V"
            else -> "M"
        }
        val otherFactions = listOf("M", "E", "V").filter { it != faction }
        return buildList {
            add("")
            for (i in 1..5) add("$faction-$i")
            add("B-1")
            add("B-2")
            add("B-3")
            add("B-4")
            add("Ace Gate")
            for (other in otherFactions) {
                add("$other-1")
                add("$other-2")
            }
        }
    }
}

