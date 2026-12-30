package com.purecomic.core.ruleengine.zscomic.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class ZsComicRuleDto(
    val sourceId: Int = 0,
    val sourceName: String = "",
    val sourceType: Int = 0,
    val baseUrl: String = "",
    val serverUrl: String = "",
    // Search
    val searchUrl: String = "",
    val searchInfoList: String = "",
    val searchInfoCid: String = "",
    val searchInfoTitle: String = "",
    val searchInfoCover: String = "",
    val searchInfoAuthor: String = "",
    val searchInfoUpdate: String = "",
    // Info / Detail
    val infoUrl: String = "",
    val parseInfoCid1: String = "",
    val parseInfoCid2: String = "",
    val parseInfoTitle: String = "",
    val parseInfoCover: String = "",
    val parseInfoIntro: String = "",
    val parseInfoAuthor: String = "",
    val parseInfoUpdate: String = "",
    val parseInfoStatus: String = "",
    // Chapter
    val chapterUrl: String = "",
    val parseChapterList: String = "",
    val parseChapterList1: String = "",
    val parseChapterPath: String = "",
    val parseChapterTitle: String = "",
    // Image & Lazy
    val imageUrl: String = "",
    val parseImageList: String = "",
    val parseImageList1: String = "",
    val parseImageUrl: String = "",
    val lazyUrl: String = "",
    val parseLazy: String = "",
    // Metadata
    val internetRestrictions: Boolean = false,
    val recommend: Boolean = false,
    val loginUrl: String = "",
    val group: String = "",
    val headers: String = "",
    val sourceRemark: String = "",
    // Category
    val categoryList: String = "",
    val categoryUrl: String = "",
    val parseCategoryList: String = "",
    val parseCategoryCid: String = "",
    val parseCategoryTitle: String = "",
    val parseCategoryCover: String = "",
    val parseCategoryAuthor: String = "",
    val parseCategoryUpdate: String = "",
    // Shunt (optional in older rules)
    val shuntUrl: String = "",
    val shuntList: String = "",
    val shuntInfo: String = "",
    // Extended optional fields
    val cfCdn: Boolean = false,
    val cfDomains: JsonElement? = null,
    val cfIps: JsonElement? = null,
    val isxz: Boolean = false,
    val sourceVersion: Int = 0,
    val updateTime: String = "",
)

@Serializable
data class ZsCategoryDto(
    val categoryUrl: String = "",
    val name: String = "",
)
