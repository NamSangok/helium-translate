package com.helium.translate.data

import com.helium.translate.model.SupportedLanguage

enum class PhraseCategory(val koreanLabel: String) {
    GREETINGS("인사 · 기본"),
    DINING("식당 · 주문"),
    TRANSIT("교통 · 길찾기"),
    SHOPPING("쇼핑 · 결제"),
    EMERGENCY("긴급 · 도움"),
}

data class LocalizedPhraseText(
    val text: String,
    val pronunciation: String? = null,
)

data class OfflinePhraseEntry(
    val id: String,
    val category: PhraseCategory,
    val translations: Map<SupportedLanguage, LocalizedPhraseText>,
) {
    fun textFor(language: SupportedLanguage): LocalizedPhraseText =
        translations[language] ?: translations.values.first()
}

object OfflinePhrasebook {

    val entries: List<OfflinePhraseEntry> = listOf(
        // 인사 · 기본
        OfflinePhraseEntry(
            id = "greet_hello",
            category = PhraseCategory.GREETINGS,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("안녕하세요, 반갑습니다.", "Annyeonghaseyo, bangapseumnida."),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("Hello, nice to meet you."),
                SupportedLanguage.SPANISH to LocalizedPhraseText("Hola, mucho gusto en conocerte."),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("こんにちは、はじめまして。", "Konnichiwa, hajimemashite."),
                SupportedLanguage.CHINESE to LocalizedPhraseText("你好，很高兴认识你。", "Nǐ hǎo, hěn gāoxìng rènshi nǐ."),
            ),
        ),
        OfflinePhraseEntry(
            id = "greet_thanks",
            category = PhraseCategory.GREETINGS,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("정말 감사합니다.", "Jeongmal gamsahamnida."),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("Thank you very much."),
                SupportedLanguage.SPANISH to LocalizedPhraseText("Muchas gracias."),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("本当にありがとうございます。", "Hontou ni arigatou gozaimasu."),
                SupportedLanguage.CHINESE to LocalizedPhraseText("非常感谢。", "Fēicháng gǎnxiè."),
            ),
        ),
        OfflinePhraseEntry(
            id = "greet_excuse_me",
            category = PhraseCategory.GREETINGS,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("실례합니다, 잠시만 여쭤봐도 될까요?", "Sillyehamnida, jamsiman yeojjwobwado doelkkayo?"),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("Excuse me, may I ask you something?"),
                SupportedLanguage.SPANISH to LocalizedPhraseText("Disculpe, ¿puedo hacerle una pregunta?"),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("すみません、少しよろしいですか？", "Sumimasen, sukoshi yoroshii desu ka?"),
                SupportedLanguage.CHINESE to LocalizedPhraseText("不好意思，请问可以打扰一下吗？", "Bù hǎoyìsi, qǐngwèn kěyǐ dǎrǎo yīxià ma?"),
            ),
        ),
        OfflinePhraseEntry(
            id = "greet_slowly",
            category = PhraseCategory.GREETINGS,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("조금만 천천히 말씀해 주시겠어요?", "Jogeumman cheoncheonhi malsseumhae jusigesseoyo?"),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("Could you please speak a little slower?"),
                SupportedLanguage.SPANISH to LocalizedPhraseText("¿Podría hablar un poco más despacio, por favor?"),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("もう少しゆっくり話していただけますか？", "Mou sukoshi yukkuri hanashite itadakemasu ka?"),
                SupportedLanguage.CHINESE to LocalizedPhraseText("请您说慢一点好吗？", "Qǐng nín shuō màn yīdiǎn hǎo ma?"),
            ),
        ),
        OfflinePhraseEntry(
            id = "greet_sorry",
            category = PhraseCategory.GREETINGS,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("죄송합니다, 잘 이해하지 못했습니다.", "Joesonghamnida, jal ihaehaji mothaesseumnida."),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("I'm sorry, I didn't quite understand."),
                SupportedLanguage.SPANISH to LocalizedPhraseText("Lo siento, no entendí bien."),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("すみません、よくわかりませんでした。", "Sumimasen, yoku wakarimasen deshita."),
                SupportedLanguage.CHINESE to LocalizedPhraseText("对不起，我没太听懂。", "Duìbuqǐ, wǒ méi tài tīngdǒng."),
            ),
        ),

        // 식당 · 주문
        OfflinePhraseEntry(
            id = "dine_table",
            category = PhraseCategory.DINING,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("두 명 자리 있을까요?", "Du myeong jari isseulkkayo?"),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("Do you have a table for two?"),
                SupportedLanguage.SPANISH to LocalizedPhraseText("¿Tiene una mesa para dos personas?"),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("2名ですが、席はありますか？", "Nimei desu ga, seki wa arimasu ka?"),
                SupportedLanguage.CHINESE to LocalizedPhraseText("请问有两位的位置吗？", "Qǐngwèn yǒu liǎng wèi de wèizhi ma?"),
            ),
        ),
        OfflinePhraseEntry(
            id = "dine_recommend",
            category = PhraseCategory.DINING,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("이 식당에서 가장 추천하는 메뉴가 뭔가요?", "I sikdangeseo gajang chucheonhaneun menyuga mwongayo?"),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("What is the most recommended dish here?"),
                SupportedLanguage.SPANISH to LocalizedPhraseText("¿Cuál es el plato que más recomiendan aquí?"),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("こちらのおすすめメニューは何ですか？", "Kochira no osusume menyuu wa nan desu ka?"),
                SupportedLanguage.CHINESE to LocalizedPhraseText("请问这里最推荐的菜是什么？", "Qǐngwèn zhèlǐ zuì tuījiàn de cài shì shénme?"),
            ),
        ),
        OfflinePhraseEntry(
            id = "dine_allergy",
            category = PhraseCategory.DINING,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("알레르기가 있어서 땅콩과 갑각류는 빼주세요.", "Allereugiga isseoseo ttangkonggwa gapgangnyuneun ppaejuseyo."),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("I have allergies, so please leave out peanuts and shellfish."),
                SupportedLanguage.SPANISH to LocalizedPhraseText("Tengo alergias, por favor sin cacahuates ni mariscos."),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("アレルギーがあるので、ピーナッツと甲殻類を抜いてください。", "Arerugii ga aru node, piinattsu to koukaku-rui o nuite kudasai."),
                SupportedLanguage.CHINESE to LocalizedPhraseText("我有过敏，请不要放花生和海鲜。", "Wǒ yǒu guòmǐn, qǐng bùyào fàng huāshēng hé hǎixiān."),
            ),
        ),
        OfflinePhraseEntry(
            id = "dine_check",
            category = PhraseCategory.DINING,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("계산서 부탁드립니다.", "Gyesanseo butakdeurimnida."),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("Could we have the check, please?"),
                SupportedLanguage.SPANISH to LocalizedPhraseText("La cuenta, por favor."),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("お会計をお願いします。", "Okaikei o onegaishimasu."),
                SupportedLanguage.CHINESE to LocalizedPhraseText("请结账。", "Qǐng jiézhàng."),
            ),
        ),

        // 교통 · 길찾기
        OfflinePhraseEntry(
            id = "transit_station",
            category = PhraseCategory.TRANSIT,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("가장 가까운 지하철역이 어디인가요?", "Gajang gakkaun jihacheolyeogi eodiingayo?"),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("Where is the nearest subway station?"),
                SupportedLanguage.SPANISH to LocalizedPhraseText("¿Dónde está la estación de metro más cercana?"),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("一番近い地下鉄の駅はどこですか？", "Ichiban chikai chikatetsu no eki wa doko desu ka?"),
                SupportedLanguage.CHINESE to LocalizedPhraseText("最近的地铁站在哪里？", "Zuìjìn de dìtiězhàn zài nǎlǐ?"),
            ),
        ),
        OfflinePhraseEntry(
            id = "transit_address",
            category = PhraseCategory.TRANSIT,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("이 주소로 가 주세요.", "I jusoro ga juseyo."),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("Please take me to this address."),
                SupportedLanguage.SPANISH to LocalizedPhraseText("Por favor, lléveme a esta dirección."),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("この住所までお願いします。", "Kono juusho made onegaishimasu."),
                SupportedLanguage.CHINESE to LocalizedPhraseText("请带我去这个地址。", "Qǐng dài wǒ qù zhège dìzhǐ."),
            ),
        ),
        OfflinePhraseEntry(
            id = "transit_time",
            category = PhraseCategory.TRANSIT,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("거기까지 얼마나 걸리나요?", "Geogikkaji eolmana geollinayo?"),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("How long does it take to get there?"),
                SupportedLanguage.SPANISH to LocalizedPhraseText("¿Cuánto tiempo se tarda en llegar allí?"),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("そこまでどのくらいかかりますか？", "Soko made donokurai kakarimasu ka?"),
                SupportedLanguage.CHINESE to LocalizedPhraseText("到那里需要多长时间？", "Dào nàlǐ xūyào duō cháng shíjiān?"),
            ),
        ),
        OfflinePhraseEntry(
            id = "transit_airport",
            category = PhraseCategory.TRANSIT,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("공항으로 가는 버스는 어디서 타나요?", "Gonghangeuro ganeun beoseuneun eodiseo tanayo?"),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("Where can I catch the bus to the airport?"),
                SupportedLanguage.SPANISH to LocalizedPhraseText("¿Dónde puedo tomar el autobús hacia el aeropuerto?"),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("空港行きのバスはどこから乗れますか？", "Kuukou-iki no basu wa doko kara noremasu ka?"),
                SupportedLanguage.CHINESE to LocalizedPhraseText("去机场的巴士在哪里坐？", "Qù jīchǎng de bāshì zài nǎlǐ zuò?"),
            ),
        ),

        // 쇼핑 · 결제
        OfflinePhraseEntry(
            id = "shop_price",
            category = PhraseCategory.SHOPPING,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("이거 얼마인가요?", "Igeo eolmaingayo?"),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("How much is this?"),
                SupportedLanguage.SPANISH to LocalizedPhraseText("¿Cuánto cuesta esto?"),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("これはいくらですか？", "Kore wa ikura desu ka?"),
                SupportedLanguage.CHINESE to LocalizedPhraseText("这个多少钱？", "Zhège duōshao qián?"),
            ),
        ),
        OfflinePhraseEntry(
            id = "shop_card",
            category = PhraseCategory.SHOPPING,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("신용카드로 결제할 수 있나요?", "Sinyongkadeuro gyeoljehal su innayo?"),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("Can I pay by credit card?"),
                SupportedLanguage.SPANISH to LocalizedPhraseText("¿Puedo pagar con tarjeta de crédito?"),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("クレジットカードで支払えますか？", "Kurejitto kaado de shiharaemasu ka?"),
                SupportedLanguage.CHINESE to LocalizedPhraseText("可以用信用卡付款吗？", "Kěyǐ yòng xìnyòngkǎ fùkuǎn ma?"),
            ),
        ),
        OfflinePhraseEntry(
            id = "shop_taxfree",
            category = PhraseCategory.SHOPPING,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("면세(Tax Free)가 가능한가요?", "Myeonsega ganeunghangayo?"),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("Is tax-free shopping available here?"),
                SupportedLanguage.SPANISH to LocalizedPhraseText("¿Ofrecen devolución de impuestos (Tax Free)?"),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("免税はできますか？", "Menzei wa dekimasu ka?"),
                SupportedLanguage.CHINESE to LocalizedPhraseText("请问这里可以退税吗？", "Qǐngwèn zhèlǐ kěyǐ tuìshuì ma?"),
            ),
        ),
        OfflinePhraseEntry(
            id = "shop_size",
            category = PhraseCategory.SHOPPING,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("다른 사이즈나 색상도 있나요?", "Dareun saijeuna saeksangdo innayo?"),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("Do you have this in another size or color?"),
                SupportedLanguage.SPANISH to LocalizedPhraseText("¿Tiene esto en otra talla o color?"),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("別のサイズや色はありますか？", "Betsu no saizu ya iro wa arimasu ka?"),
                SupportedLanguage.CHINESE to LocalizedPhraseText("这个有别的尺码或颜色吗？", "Zhège yǒu biéde chǐmǎ huò yánsè ma?"),
            ),
        ),

        // 긴급 · 도움
        OfflinePhraseEntry(
            id = "emerg_help",
            category = PhraseCategory.EMERGENCY,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("도와주세요! 긴급 상황입니다.", "Dowajuseyo! Gingeup sanghwangimnida."),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("Please help me! It's an emergency."),
                SupportedLanguage.SPANISH to LocalizedPhraseText("¡Por favor ayúdeme! Es una emergencia."),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("助けてください！緊急です。", "Tasukete kudasai! Kinkyuu desu."),
                SupportedLanguage.CHINESE to LocalizedPhraseText("请帮帮我！这是紧急情况。", "Qǐng bāngbang wǒ! Zhè shì jǐnjí qíngkuàng."),
            ),
        ),
        OfflinePhraseEntry(
            id = "emerg_hospital",
            category = PhraseCategory.EMERGENCY,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("가장 가까운 병원이나 약국이 어디인가요?", "Gajang gakkaun byeongwonina yakgugi eodiingayo?"),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("Where is the nearest hospital or pharmacy?"),
                SupportedLanguage.SPANISH to LocalizedPhraseText("¿Dónde está el hospital o la farmacia más cercana?"),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("一番近い病院か薬局はどこですか？", "Ichiban chikai byouin ka yakkyoku wa doko desu ka?"),
                SupportedLanguage.CHINESE to LocalizedPhraseText("最近的医院或药店在哪里？", "Zuìjìn de yīyuàn huò yàodiàn zài nǎlǐ?"),
            ),
        ),
        OfflinePhraseEntry(
            id = "emerg_lost",
            category = PhraseCategory.EMERGENCY,
            translations = mapOf(
                SupportedLanguage.KOREAN to LocalizedPhraseText("여권(지갑)을 잃어버렸습니다. 경찰서가 어디인가요?", "Yeogwoneul ireobeoryeosseumnida. Gyeongchalseoga eodiingayo?"),
                SupportedLanguage.ENGLISH to LocalizedPhraseText("I lost my passport/wallet. Where is the police station?"),
                SupportedLanguage.SPANISH to LocalizedPhraseText("Perdí mi pasaporte/billetera. ¿Dónde está la comisaría?"),
                SupportedLanguage.JAPANESE to LocalizedPhraseText("パスポート（財布）をなくしました。警察署はどこですか？", "Pasupooto (saifu) o nakushimashita. Keisatsusho wa doko desu ka?"),
                SupportedLanguage.CHINESE to LocalizedPhraseText("我的护照（钱包）丢了。警察局在哪里？", "Wǒ de hùzhào (qiánbāo) diū le. Jǐngchájú zài nǎlǐ?"),
            ),
        ),
    )

    fun byCategory(category: PhraseCategory): List<OfflinePhraseEntry> =
        entries.filter { it.category == category }

    fun search(query: String, source: SupportedLanguage, target: SupportedLanguage): List<OfflinePhraseEntry> {
        val q = query.trim()
        if (q.isEmpty()) return entries
        return entries.filter { entry ->
            entry.textFor(source).text.contains(q, ignoreCase = true) ||
                entry.textFor(target).text.contains(q, ignoreCase = true) ||
                entry.textFor(target).pronunciation?.contains(q, ignoreCase = true) == true
        }
    }
}
