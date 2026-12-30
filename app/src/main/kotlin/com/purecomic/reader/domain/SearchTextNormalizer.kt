package com.purecomic.reader.domain

/**
 * Pure Kotlin text normalizer for comic search matching, multi-source title aggregation,
 * and keyword highlighting.
 *
 * Handles:
 * - Full-width to half-width ASCII conversion
 * - Stripping bracketed edition/tag noise (e.g. `(全彩)`, `【高清】`, `[汉化]`)
 * - Built-in lightweight Traditional-to-Simplified Chinese mapping (zero external dictionary deps)
 * - Highlight range resolution on the original title string
 */
object SearchTextNormalizer {

    private val BRACKET_NOISE_REGEX = Regex("【[^】]*】|\\([^)]*\\)|（[^）]*）|\\[[^\\]]*\\]")
    private val NON_CONTENT_REGEX = Regex("[\\s\\p{Punct}\\u3000-\\u303F\\uFF00-\\uFFEF]+")
    private val TOKEN_SPLIT_REGEX = Regex("[\\s\\p{Punct}\\u3000-\\u303F\\uFF00-\\uFFEF]+")

    fun normalizeForKey(text: String): String {
        val stripped = stripBracketNoise(text)
        val base = stripped.ifBlank { text }
        val folded = foldChars(base)
        return NON_CONTENT_REGEX.replace(folded, "")
    }

    fun normalizeForTokens(text: String): List<String> {
        val stripped = stripBracketNoise(text)
        val base = stripped.ifBlank { text }
        val folded = foldChars(base)
        return TOKEN_SPLIT_REGEX.split(folded).filter { it.isNotBlank() }
    }

    fun foldChars(input: String): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder(input.length)
        for (ch in input) {
            sb.append(foldChar(ch))
        }
        return sb.toString()
    }

    /**
     * Finds character index ranges in [rawText] that match [rawQuery] after full-width,
     * case, and Traditional/Simplified normalization (ignoring punctuation/whitespace gaps).
     */
    fun findHighlightRanges(rawText: String, rawQuery: String): List<IntRange> {
        if (rawText.isBlank() || rawQuery.isBlank()) return emptyList()
        val normChars = StringBuilder(rawText.length)
        val origIndices = IntArray(rawText.length)
        var count = 0
        for (i in rawText.indices) {
            val folded = foldChar(rawText[i])
            if (!isIgnoredForHighlight(folded)) {
                normChars.append(folded)
                origIndices[count++] = i
            }
        }
        if (count == 0) return emptyList()
        val hay = normChars.toString()

        val fullKey = normalizeForKey(rawQuery)
        val ranges = mutableListOf<IntRange>()
        if (fullKey.isNotEmpty()) {
            collectMatches(hay, fullKey, origIndices, ranges)
        }
        if (ranges.isEmpty()) {
            val tokens = normalizeForTokens(rawQuery).filter { it.isNotEmpty() }.distinct()
            for (token in tokens) {
                collectMatches(hay, token, origIndices, ranges)
            }
        }
        return mergeRanges(ranges)
    }

    private fun collectMatches(
        hay: String,
        needle: String,
        origIndices: IntArray,
        out: MutableList<IntRange>,
    ) {
        var from = 0
        while (from <= hay.length - needle.length) {
            val idx = hay.indexOf(needle, from)
            if (idx < 0) break
            val startOrig = origIndices[idx]
            val endOrig = origIndices[idx + needle.length - 1]
            out.add(startOrig..endOrig)
            from = idx + needle.length
        }
    }

    private fun mergeRanges(ranges: List<IntRange>): List<IntRange> {
        if (ranges.size <= 1) return ranges
        val sorted = ranges.sortedBy { it.first }
        val merged = mutableListOf(sorted.first())
        for (i in 1 until sorted.size) {
            val cur = sorted[i]
            val prev = merged.last()
            if (cur.first <= prev.last + 1) {
                merged[merged.lastIndex] = prev.first..maxOf(prev.last, cur.last)
            } else {
                merged.add(cur)
            }
        }
        return merged
    }

    private fun stripBracketNoise(text: String): String =
        BRACKET_NOISE_REGEX.replace(text, " ").trim()

    private fun isIgnoredForHighlight(ch: Char): Boolean =
        ch.isWhitespace() || NON_CONTENT_REGEX.matches(ch.toString())

    private fun foldChar(ch: Char): Char {
        val half = when {
            ch == '\u3000' -> ' '
            ch in '\uFF01'..'\uFF5E' -> (ch.code - 0xFEE0).toChar()
            else -> ch
        }
        val lower = half.lowercaseChar()
        return TRAD_TO_SIMP[lower] ?: lower
    }

    // Interleaved (Traditional, Simplified) pairs — paired layout prevents any index drift.
    private const val TRAD_SIMP_PAIRS =
        "滅灭艦舰學学戀恋愛爱國国書书畫画龍龙劍剑戰战夢梦轉转異异無无與与為为這这個个來来後后時时間间開开關关門门風风飛飞電电車车東东馬马魚鱼鳥鸟黃黄黑黑點点齊齐" +
            "進进擊击盜盗賊贼獵猎銀银咒咒術术迴回鏈链鋸锯諜谍籃篮網网藍蓝鎖锁監监獄狱約约島岛聖圣鬥斗機机鋼钢彈弹紀纪櫻樱亂乱偵侦蠟蜡輝辉讓让" +
            "墜坠貸贷葬葬藥药獨独萊莱職职錄录從从砲炮運运園园殺杀災灾鍊炼師师驅驱執执帳帐蟲虫獸兽亞亚隊队淵渊寶宝級级讀读視视羅罗陸陆蒼苍傳传詭诡紅红鎮镇靈灵霧雾鏢镖長长賜赐巔巅萬万煉炼訣诀絕绝說说終终極极" +
            "業业叢丛絲丝丟丢兩两嚴严喪丧豐丰臨临麗丽舉举義义烏乌樂乐喬乔習习鄉乡買买爭争虧亏雲云產产親亲億亿僅仅倉仓儀仪們们價价眾众優优會会傘伞偉伟傷伤倫伦偽伪體体餘余傭佣側侧僑侨傑杰備备兒儿兌兑黨党蘭兰興兴養养內内冊册寫写軍军農农衝冲決决況况凍冻淨净淒凄準准涼凉凌凌減减湊凑幾几鳳凤憑凭凱凯函函鑿凿劉刘則则剛刚創创刪删別别劑剂劇剧勸劝辦办務务動动勵励勁劲勞劳勢势勳勋匯汇區区醫医華华協协單单賣卖衛卫卻却廠厂廳厅歷历厲厉壓压厭厌廁厕廂厢廈厦廚厨縣县參参雙双發发變变敘叙疊叠葉叶號号嘆叹籲吁嚇吓嗎吗噸吨聽听啟启吳吴員员響响啞哑嘩哗喚唤喪丧團团圖图圓圆場场塊块堅坚壇坛壞坏壟垄壘垒墾垦壯壮壽寿夠够夥伙頭头誇夸夾夹奪夺奮奋獎奖奧奥妝妆婦妇媽妈娛娱嬰婴寧宁實实審审寬宽寵宠將将專专尋寻對对導导爾尔塵尘屢屡層层屬属崗岗峽峡嶽岳帥师帶带幀帧幫帮幣币幹干廣广莊庄慶庆庫库應应廟庙龐庞廢废張张強强歸归當当彙汇彥彦徹彻徑径復复徵征憶忆態态總总恆恒恥耻悅悦惡恶懼惧慘惨懲惩懶懒懷怀懸悬戲戏戶户撲扑擴扩掃扫揚扬擾扰撫抚拋抛搶抢護护報报擔担擬拟攏拢揀拣擁拥攔拦撥拨擇择摯挚捕捕撈捞損损撿捡換换搗捣據据採采接接控控掩掩擲掷揮挥援援搖摇搜搜攜携攝摄擺摆攤摊撐撑撒撒撕撕撞撞撤撤播播撰撰撻挞撼撼擂擂擅擅操操擎擎擒擒擠挤擦擦擱搁攀攀攏拢攪搅攬揽" +
            "敗败敵敌數数斂敛斃毙齋斋斷断旋旋無无時时晉晋曉晓晝昼暫暂暢畅曆历曖暧曠旷曬晒書书會会朧胧權权楊杨構构槍枪楓枫櫃柜標标棟栋欄栏樹树棲栖樣样橋桥樺桦槳桨棄弃棋棋樓楼榮荣樞枢橫横檢检檻槛歡欢歲岁殲歼殘残殼壳毀毁氣气氫氢匯汇漢汉溝沟澤泽濟济瀏浏渾浑濃浓濤涛澇涝漣涟渦涡渙涣滌涤潤润澗涧漲涨澀涩澱淀涵涵溫温港港游游湧涌源源濕湿滿满濾滤濫滥濱滨灘滩滴滴滾滚漁渔漆漆演演漫漫漬渍漸渐漿浆潔洁潛潜潮潮潰溃澄澄澆浇澈澈濺溅瀆渎瀉泻瀋沈瀕濒瀝沥瀟潇瀾澜灌灌灑洒灣湾燈灯燦灿爐炉煉炼煌煌照照熏熏熱热燃燃營营燥燥燭烛燴烩爆爆爍烁爛烂" +
            "爺爷犧犠狀状猶犹獨独狹狭獅狮獻献環环現现瑪玛瑣琐瓊琼瑤瑶璽玺產产畢毕畫画異异療疗瘋疯瘍疡癒愈癌癌皺皱盡尽監监盤盘盧卢眾众睜睁瞞瞒瞭了矚瞩礦矿碼码磚砖硯砚確确磁磁礙碍礫砾祿禄禮礼禱祷種种稱称稅税穩稳稿稿穀谷積积穎颖穗穗穫获窮穷竊窃窯窑窗窗竄窜競竞筆笔筍笋策策算算管管築筑節节範范篩筛簽签簡简籃篮籌筹籍籍籠笼類类糧粮粹粹糾纠紀纪約约紅红納纳紐纽純纯紗纱紙纸級级紛纷素素紡纺索索緊紧紫紫紮扎累累細细紳绅紹绍絡络絕绝絞绞統统繪绘給给絢绚絨绒綁绑綏绥經经綜综綠绿維维綱纲綴缀綵彩綸纶綺绮綻绽綾绫綿绵緋绯緒绪線线緝缉緞缎締缔緣缘編编緩缓緬缅緯纬練练緻致縛缚縫缝縮缩縱纵縷缕總总績绩繁繁織织繞绕繳缴繹继繼继繽缤續续纏缠纖纤纜缆罰罚罷罢罵骂羅罗羈羁義义翔翔翹翘翰翰聖圣聘聘聚聚聞闻聯联聰聪聲声職职聽听聾聋肅肃腸肠膚肤膠胶膩腻膽胆臉脸臟脏臨临舉举舊旧艙舱艷艳藝艺節节蒼苍蘇苏蘋苹範范榮荣藥药荷荷莊庄萊莱蓮莲獲获瑩莹營营蕭萧薩萨葉叶著著葡葡董董葦苇葬葬蔥葱蒙蒙蒜蒜蒸蒸蓄蓄蓉蓉蓋盖藍蓝蔓蔓蔚蔚蔣蒋蔬蔬蔭荫蔽蔽蕉蕉蕊蕊蕩荡蕪芜蕾蕾薄薄薑姜薦荐薪薪薯薯薰薰藉藉藏藏藝艺藤藤藩藩藻藻蘆芦蘊蕴蘑蘑蘭兰蘿萝" +
            "處处虛虚虜虏號号虧亏蝕蚀蠟蜡蟬蝉蟻蚁蠶蚕衛卫衝冲裝装裡里補补製制複复褲裤襖袄覆覆見见觀观規规覓觅視视覽览覺觉觸触計计訂订認认討讨讓让訓训議议訊讯記记講讲訝讶許许論论訟讼諷讽設设訪访訣诀證证評评詛诅識识詐诈訴诉診诊詞词詔诏譯译試试詩诗詰诘誠诚誅诛話话誕诞詢询詣诣該该詳详詫诧誇夸誌志誓誓誘诱語语誠诚誡诫誣诬誤误誦诵誨诲說说誰谁課课誼谊調调諂谄諒谅談谈請请諦谛諧谐諫谏諭谕諮咨諱讳諳谙諸诸諺谚諾诺謀谋謁谒謂谓謄誊謊谎謎谜謗谤謙谦謝谢謠谣謨谟謫谪謬谬譚谭譜谱警警譯译護护譽誉讀读變变讒谗讚赞豈岂豎竖豐丰豬猪貓猫貞贞負负財财貢贡貧贫貨货販贩貪贪貫贯責责貯贮貳贰貴贵貶贬買买貸贷費费貼贴賀贺貽贻貿贸賃赁賄贿資资賈贾賊贼賑赈賓宾賜赐賞赏賠赔賢贤賣卖賦赋質质賬账賭赌賴赖賺赚購购賽赛贅赘贈赠贊赞贏赢趕赶趙赵趨趋跡迹踐践踴踊軀躯軌轨軍军軒轩軟软轉转輪轮轟轰輕轻載载較较輔辅輛辆輩辈輝辉輯辑輸输輻辐轄辖轍辙轎轿辭辞辯辩農农迅迅迎迎還还這这進进遠远違违連连遲迟跡迹退退送送逃逃逆逆選选遜逊透透逐逐遞递途途逕径逗逗通通逝逝速速造造逢逢逮逮週周逸逸逼逼逾逾遁遁遂遂遇遇遊游運运遍遍過过遏遏遐遐道道達达遙遥適适遭遭遮遮遷迁遺遗遼辽邁迈邊边邏逻郵邮鄰邻鄭郑鄧邓醜丑醬酱釀酿釁衅釋释釐厘" +
            "針针釘钉釣钓鈍钝鈔钞鈕钮鈞钧鈴铃鐵铁鉑铂鉛铅鉚铆鉤钩銅铜鋁铝銀银鑄铸鋪铺鏈链銷销鎖锁鋤锄鍋锅鋒锋鋅锌銳锐錯错錨锚錫锡鑼锣錘锤錦锦錠锭鍵键鋸锯鋼钢錄录錐锥錢钱鍍镀鍛锻鎮镇鎧铠鎳镍鏡镜鐘钟鑑鉴礦矿鑰钥鑲镶鑽钻鑿凿長长門门閃闪閉闭問问闖闯閏闰閑闲間间悶闷閘闸鬧闹閨闺聞闻閥阀閣阁閱阅閹阉閻阎闡阐闊阔闌阑闢辟闕阙關关隊队階阶隔隔際际障障隨随險险隱隐隸隶隻只雄雄雅雅集集雇雇雕雕雖虽雙双雜杂雞鸡離离難难雲云電电霧雾靈灵靜静韋韦韌韧韓韩韻韵頁页頂顶頃顷項项順顺須须頑顽顧顾頓顿頒颁頌颂預预領领頗颇頸颈頻频顆颗題题額额顏颜願愿顛颠類类顯显風风飄飘飆飙飛飞飢饥飯饭飲饮飼饲飽饱飾饰餃饺餅饼養养餌饵餐餐餘余餚肴館馆饋馈饒饶饗飨馬马馮冯馴驯馳驰驅驱駁驳駐驻駝驼駕驾駛驶駭骇駱骆驗验騎骑騙骗騷骚驟骤髒脏體体高高髮发鬆松鬍胡鬚须鬥斗鬧闹鬱郁鬼鬼魂魂魅魅魔魔魚鱼魯鲁鮮鲜鯉鲤鯊鲨鯨鲸鰓鳃鱷鳄鳥鸟鳩鸠鳳凤鳴鸣鴉鸦鴨鸭鴻鸿鵝鹅鶴鹤鷹鹰鷲鹫鸞鸾鹼碱鹽盐麥麦麵面麻麻麼么黃黄黑黑點点黨党齊齐齒齿齡龄龍龙龜龟"

    private val TRAD_TO_SIMP: Map<Char, Char> = buildMap(TRAD_SIMP_PAIRS.length / 2) {
        require(TRAD_SIMP_PAIRS.length % 2 == 0) { "TRAD_SIMP_PAIRS must have even length" }
        var i = 0
        while (i + 1 < TRAD_SIMP_PAIRS.length) {
            val t = TRAD_SIMP_PAIRS[i]
            val s = TRAD_SIMP_PAIRS[i + 1]
            if (t != s && t !in this) {
                put(t, s)
            }
            i += 2
        }
    }
}
