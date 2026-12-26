package com.example.daijiameter.util

/**
 * 将逆地理编码结果整理为两级展示：
 * - primary：优先显示可精确定位的小区/店铺，否则显示街道/乡镇；
 * - secondary：省、市、区县、街道等补充地址，使用小号字体展示。
 *
 * 历史订单只保存了完整地点字符串，因此这里也兼容从旧字符串中恢复两级展示。
 */
data class LocationDisplay(
    val primary: String,
    val secondary: String = "",
    val isExactPlace: Boolean = false
) {
    val fullName: String
        get() = listOf(primary.trim(), secondary.trim())
            .filter { it.isNotEmpty() }
            .joinToString(SEPARATOR)

    companion object {
        private const val SEPARATOR = " · "
        private val separatorRegex = Regex("\\s*[·•|｜]\\s*")
        private val commaRegex = Regex("\\s*[,，]\\s*")
        private val whitespaceRegex = Regex("\\s+")
        private val houseNumberRegex = Regex("^[0-9０-９]+号(?:楼)?$")

        private val countryNames = setOf("中国", "中华人民共和国", "china", "chn")
        private val municipalities = setOf("北京市", "上海市", "天津市", "重庆市")
        private val genericPlaceNames = setOf(
            "住宅", "住宅小区", "商住楼", "公寓", "楼", "building", "yes",
            "apartments", "house", "residential", "restaurant", "cafe", "school",
            "hospital", "parking", "fuel", "pharmacy", "supermarket", "bank", "hotel"
        )

        private val provinceSuffixRegex = Regex("(省|自治区|特别行政区)$")
        private val citySuffixRegex = Regex("(市|自治州|地区|盟)$")
        private val districtSuffixRegex = Regex("(区|县|旗|自治县|自治旗)$")
        private val areaSuffixRegex = Regex("(街道|镇|乡|村|嘎查|苏木|社区)$")
        private val nonCitySuffixes = listOf(
            "超市", "菜市", "夜市", "集市", "门市", "花市", "鸟市", "车市", "早市", "晚市"
        )
        private val nonDistrictSuffixes = listOf("小区", "景区", "校区", "园区", "街区")
        private val roadSuffixRegex = Regex(
            "(?:[东西南北中]{1,2})?" +
                "(?:大道|大街|公路|高速|环路|路|街|巷|弄|胡同|国道|省道|县道|乡道|桥|隧道)" +
                "(?:[东西南北中]{1,2})?$"
        )
        private val roadWithNumberRegex = Regex(
            "(?:大道|大街|公路|高速|环路|路|街|巷|弄|胡同).{0,12}?" +
                "(?:\\d+|[零一二三四五六七八九十百]+)号"
        )

        /**
         * 从旧版“A · B · C”完整地址或新版“主地点 · 补充地址”中恢复展示结构。
         */
        fun fromFullName(raw: String): LocationDisplay {
            val segments = splitSegments(raw)
                .map(::cleanSegment)
                .filter { it.isNotEmpty() && !isCountry(it) }
                .distinct()
            if (segments.isEmpty()) return LocationDisplay("")

            val first = segments.first()
            val remaining = segments.drop(1).toMutableList()
            val primary: String

            if (isAdministrativeOnly(first) || isHouseNumberOnly(first)) {
                val candidate = remaining.firstOrNull {
                    !isAdministrativeOnly(it) && !isHouseNumberOnly(it)
                }
                if (candidate != null) {
                    primary = candidate
                    remaining.remove(candidate)
                } else {
                    primary = segments
                        .filterNot(::isHouseNumberOnly)
                        .maxByOrNull(::orderOf)
                        ?: first
                    remaining.removeAll { it == primary }
                }
            } else {
                primary = first
            }

            val secondary = remaining
                .sortedBy(::orderOf)
                .joinToString("")

            return LocationDisplay(
                primary = primary,
                secondary = secondary,
                isExactPlace = isExactPlaceName(primary)
            )
        }

        /**
         * 使用逆地理编码得到的结构化字段构造展示结果。
         * 有精确 POI 时 POI 作为主标题；否则道路/街道作为主标题。
         */
        fun fromParts(
            poiName: String,
            street: String,
            regionParts: List<String>
        ): LocationDisplay {
            val rawPoi = cleanSegment(poiName)
            val rawStreet = cleanSegment(street)
            val regions = mutableListOf<String>()
            for (part in regionParts.map(::cleanSegment).sortedBy(::orderOf)) {
                if (part.isEmpty() || isCountry(part)) continue
                addDistinct(regions, part)
            }

            val poiIsStreet = rawPoi.isNotEmpty() && rawStreet == rawPoi
            val exactPoi = if (
                rawPoi.isNotEmpty() &&
                !poiIsStreet &&
                isExactPlaceName(rawPoi)
            ) {
                rawPoi
            } else {
                ""
            }
            val streetFallback = rawStreet.ifBlank {
                if (!poiIsStreet && isStreetName(rawPoi)) rawPoi else ""
            }

            val primary: String
            val secondary = mutableListOf<String>()
            when {
                exactPoi.isNotEmpty() -> {
                    primary = exactPoi
                    for (part in regions) {
                        if (part != primary) addDistinct(secondary, part)
                    }
                    if (streetFallback.isNotEmpty()) addDistinct(secondary, streetFallback)
                }

                streetFallback.isNotEmpty() -> {
                    primary = streetFallback
                    for (part in regions) {
                        if (part != primary) addDistinct(secondary, part)
                    }
                }

                regions.isNotEmpty() -> {
                    primary = regions.maxByOrNull(::orderOf) ?: regions.first()
                    for (part in regions) {
                        if (part != primary) addDistinct(secondary, part)
                    }
                }

                else -> return LocationDisplay("")
            }

            return LocationDisplay(
                primary = primary,
                secondary = secondary.joinToString(""),
                isExactPlace = isExactPlaceName(primary)
            )
        }

        /**
         * 是否为可精确到小区、店铺、楼宇等名称，而不是行政区或道路。
         */
        fun isExactPlaceName(value: String): Boolean {
            val text = cleanSegment(value)
            if (text.isEmpty()) return false
            if (isHouseNumberOnly(text)) return false
            if (isAdministrativeOnly(text) || isAreaName(text) || isRoadName(text)) return false
            return text.lowercase() !in genericPlaceNames
        }

        fun isStreetName(value: String): Boolean {
            val text = cleanSegment(value)
            return isRoadName(text) || isAreaName(text)
        }

        private fun splitSegments(raw: String): List<String> {
            val text = raw.replace('\n', ' ').trim()
            if (text.isEmpty()) return emptyList()
            val separated = text.split(separatorRegex)
            return if (separated.size > 1) separated else text.split(commaRegex)
        }

        private fun cleanSegment(value: String): String =
            value.trim()
                .trim(' ', ',', '，', '·', '•', '|', '｜')
                .replace(whitespaceRegex, " ")

        private fun isCountry(value: String): Boolean =
            value.lowercase() in countryNames

        private fun isProvinceName(value: String): Boolean =
            value in municipalities || provinceSuffixRegex.containsMatchIn(value)

        private fun isCityName(value: String): Boolean =
            value !in municipalities &&
                nonCitySuffixes.none { value.endsWith(it) } &&
                citySuffixRegex.containsMatchIn(value)

        private fun isDistrictName(value: String): Boolean =
            !isCityName(value) &&
                nonDistrictSuffixes.none { value.endsWith(it) } &&
                districtSuffixRegex.containsMatchIn(value)

        private fun isAdministrativeOnly(value: String): Boolean =
            isProvinceName(value) || isCityName(value) || isDistrictName(value)

        private fun isHouseNumberOnly(value: String): Boolean =
            houseNumberRegex.matches(value)

        private fun isAreaName(value: String): Boolean =
            areaSuffixRegex.containsMatchIn(value)

        private fun isRoadName(value: String): Boolean =
            roadSuffixRegex.containsMatchIn(value) ||
                roadWithNumberRegex.containsMatchIn(value)

        private fun orderOf(value: String): Int = when {
            isProvinceName(value) -> 0
            isCityName(value) -> 1
            isDistrictName(value) -> 2
            isAreaName(value) -> 3
            isRoadName(value) -> 4
            else -> 5
        }

        private fun addDistinct(target: MutableList<String>, value: String) {
            if (value.isEmpty() || target.any { it == value }) return
            val index = target.indexOfFirst {
                it.contains(value) || value.contains(it)
            }
            if (index < 0) {
                target.add(value)
            } else if (value.length > target[index].length) {
                target[index] = value
            }
        }
    }
}
