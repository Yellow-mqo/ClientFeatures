"""OpenStreetMapの路線(関東とその周り)から、Rail Mapに同梱する路線データを作ります。

使い方: py -I tools/build_rail_routes.py [--cache 取得したJSONの保存先]
キャッシュのファイルがあれば取得せずに使います。データは(C) OpenStreetMap contributors、ODbL 1.0です。
"""
import argparse, collections, csv, gzip, heapq, json, math, pathlib, re, struct, sys, time, urllib.parse, urllib.request

# 名前 | 記号 | 色 | リレーションの番号 | 環状なら1、反対側の線路が混ざっていて一番長い部分だけを使うなら2、すれ違い用の線路が混ざっていて除くなら両端の駅
ROUTES = """
JR山手線|JY|80C241|1972920|1
JR京浜東北線・根岸線|JK|00B2E5|5195691
JR東海道線|JT|F68B1E|12014185
JR横須賀・総武快速線|JO|0067C0|21262040
JR中央線快速|JC|F15A22|12022275
JR中央本線|CO|0067C0|9069258
JR青梅線|JC|F15A22|11814887
JR青梅線(短絡線)|JC|F15A22|18788965
JR五日市線|JC|F15A22|1984869
JR中央・総武線各駅停車|JB|FFD400|3351488
JR埼京線|JA|00AC9B|21361897
JR川越線|JA|00AC9B|11953294
JR湘南新宿ライン(高崎線・東海道線)|JS|E21F26|5419188
JR湘南新宿ライン(宇都宮線・横須賀線)|JS|E21F26|4684035
JR宇都宮線|JU|F68B1E|12210362
JR高崎線|JU|F68B1E|5430810
JR常磐線快速|JJ|00B261|10757873
JR常磐線各駅停車|JL|868587|10025276
JR常磐線||0067C0|1872548
JR京葉線|JE|C9252F|5326726
JR武蔵野線|JM|F15A22|9486466
JR武蔵野線(東京方面)|JE|C9252F|14656632
JR武蔵野線(南船橋方面)|JE|C9252F|9486466
JR南武線|JN|FFD400|1834403
JR南武支線|JN|FFD400|14284669
JR横浜線|JH|80C241|18100867
JR鶴見線|JI|FFD400|11776970
JR鶴見線海芝浦支線|JI|FFD400|11777029
JR鶴見線大川支線|JI|FFD400|11776971
JR相模線|JG|009793|1942949
JR八高南線|JW|A8A39D|14323630
JR八高北線||A8A39D|21268982
JR成田線(空港)||00B261|14298709
JR成田線我孫子支線||00B261|10928742
JR成田線||00B261|3139193|2
JR総武本線||FFC20D|14303195
JR外房線||DB4028|1949528
JR内房線||00B2E5|17055693
JR内房線(君津以南)||00B2E5|14303807
JR久留里線||00B2A9|2301215
JR御殿場線|CB|F68B1E|12032382
東海道新幹線||0072BA|9802525
東北新幹線||008000|9326156
上越・北陸新幹線||F15A22|13098206
東京メトロ銀座線|G|FF9500|8026074
東京メトロ丸ノ内線|M|F62E36|443282
東京メトロ丸ノ内支線|Mb|F62E36|8015931
東京メトロ日比谷線|H|B5B5AC|443272
東京メトロ東西線|T|009BBF|5371620
東京メトロ千代田線|C|00BB85|21780070
東京メトロ有楽町線|Y|C1A470|443269
東京メトロ半蔵門線|Z|8F76D6|443279
東京メトロ南北線|N|00AC9B|7730199
東京メトロ副都心線|F|9C5E31|5375678
都営浅草線|A|E85298|3302734
都営三田線|I|0079C2|443286
都営新宿線|S|6CBB5A|8019858
都営大江戸線|E|B6007A|3355612
都電荒川線(東京さくらトラム)|SA|D85B81|1952418
日暮里・舎人ライナー|NT|D142A2|3423146
東京臨海高速鉄道りんかい線|R|00418E|3304256
東京臨海新交通臨海線(ゆりかもめ)|U|27404E|3300716
東京モノレール羽田空港線|MO|003685|3417174
多摩都市モノレール|TT|27625E|3417185
首都圏新都市鉄道常磐新線(つくばエクスプレス)|TX|000084|4589046
東急東横線|TY|DA0442|9288982
東急目黒線|MG|009CD2|9340969
東急田園都市線|DT|20A288|9341815
東急大井町線|OM|F18C43|9341647
東急池上線|IK|EE86A7|9342008
東急多摩川線|TM|AE0378|9343886
東急世田谷線|SG|FCC70D|7215409
東急新横浜線|SH|AA418C|14681766
東急こどもの国線|KD|0068B7|5219728
小田急小田原線|OH|2288CC|9483158
小田急江ノ島線|OE|2288CC|14489075
小田急多摩線|OT|2288CC|9504629
京王線|KO|DD0077|11271039
京王新線|KO|DD0077|10056053
京王相模原線|KO|DD0077|11299750
京王高尾線|KO|DD0077|14306815
京王競馬場線|KO|DD0077|11688125
京王動物園線|KO|DD0077|11270762
京王井の頭線|IN|000088|11602038
西武池袋線|SI|F08300|9477760
西武池袋線(飯能以西)|SI|F08300|11763512
西武秩父線|SI|F08300|1926312
西武有楽町線|SI|F08300|10029924
西武豊島線|SI|F08300|10961873
西武狭山線|SI|F08300|11587709
西武新宿線|SS|00A6BF|9506864
西武拝島線|SS|00A6BF|9507232
西武国分寺線|SK|00A840|1947329
西武西武園線|SK|00A840|5486513
西武多摩湖線|ST|F5A200|1947331
西武多摩川線|SW|ED6C00|11727092
西武山口線(レオライナー)|SY|E60012|9338169
東武伊勢崎線(東武スカイツリーライン)|TS|0F6CC3|5392090
東武伊勢崎線(押上〜曳舟)|TS|0F6CC3|11065584
東武亀戸線|TS|0F6CC3|5219680
東武大師線|TS|0F6CC3|5219659
東武伊勢崎線|TI|FF0000|11703931
東武日光線|TN|FFA500|1872553
東武野田線(東武アーバンパークライン)|TD|33CCFF|14309204
東武東上線|TJ|004098|10032085
東武越生線|TJ|004098|11700879
京成本線|KS|005AAA|9479857
京成押上線|KS|005AAA|9480126
京成金町線|KS|005AAA|9480251
京成千葉線|KS|005AAA|2060618
京成千原線|KS|005AAA|2060696
京成松戸線(新京成線)|KS|EF59A1|11501094
京成成田空港線(成田スカイアクセス線)|KS|EF7A00|3340252
北総鉄道北総線|HS|00BDF2|3340250
東葉高速鉄道東葉高速線|TR|02AC39|9283468
埼玉高速鉄道埼玉高速鉄道線(埼玉スタジアム線)|SR|3564AF|7002081
京急本線|KK|00BFFF|9498719
京急空港線|KK|00BFFF|3340251
京急大師線|KK|00BFFF|9499381
京急逗子線|KK|00BFFF|9499867
京急線快特(三崎口)|KK|00BFFF|21320563
相鉄本線|SO|0C1E56|10358686
相鉄いずみ野線|SO|0C1E56|22580703
相鉄新横浜線|SO|0C1E56|14681763
相鉄・JR直通線|JA|00AC9B|10322300
横浜高速鉄道みなとみらい線|MM|09357F|1905260
横浜市営地下鉄ブルーライン|B|0070C0|1905261
横浜市営地下鉄グリーンライン|G|00A040|3444217
金沢シーサイドライン||004EA2|5503503
江ノ島電鉄江ノ島電鉄線|EN|006400|9499956
湘南モノレール|SMR|E60012|7715259
埼玉新都市交通伊奈線(ニューシャトル)|NS|10A899|9346453
関東鉄道常総線||0067C0|1949292
関東鉄道竜ヶ崎線||0067C0|11832174
小湊鉄道線||E60012|14706932
伊豆箱根鉄道大雄山線|ID|0067C0|11992684
山万ユーカリが丘線||3A3A9F|9603897
流鉄流山線|RN|FF6600|11588621
千葉都市モノレール1号線||23AC38|3952114
千葉都市モノレール2号線||EA5413|3952117
ディズニーリゾートライン|DL|7A6FB0|3941253|1
JR両毛線||FFD400|21708108
JR水戸線||0067C0|1949283
JR日光線||880022|1872550|日光 宇都宮
JR東金線||F15A22|1949529
JR鹿島線||C56E2E|18469350
JR伊東線|JT|F68B1E|12014424
東武佐野線|TI|FF0000|1949291
東武小泉線|TI|FF0000|1949385
東武小泉線(東小泉〜太田)|TI|FF0000|11801905
東武桐生線|TI|FF0000|1949386
東武宇都宮線|TN|FFA500|1949384
京成東成田線|KS|005AAA|3347989
芝山鉄道|SR|00883A|9486564
秩父鉄道|CR|0050AA|1926309
上毛電鉄||2FB8C6|11804680
わたらせ渓谷鐵道|WK|AA4A30|1949287|桐生 間藤
真岡鐵道||009944|1949285
宇都宮ライトレール宇都宮芳賀ライトレール線(ライトライン)||F2B700|12419659
いすみ鉄道||F5C400|5748913
箱根登山鉄道(小田原〜箱根湯本)|OH|A72126|11072815
箱根登山鉄道(箱根湯本〜強羅)|OH|A72126|10535228
富士急行線|FJ|0033DD|1982965
銚子電鉄|CD|85C04A|906154
"""
# 同じ線路を走る系統が重なりすぎないよう、取得した路線を駅で区切って作り直します。
# 新しい名前: 使う区間の並び(元の路線, 始点の駅, 終点の駅)。Noneは元の端まで、「>路線」はその路線の線路へ合流する所までです。
# 4つ目の値は、合流したとみなす線路との間隔(m)です。
# 合流する所より手前に2つ目の駅がなければ、合流する所を名前のない終点として加えます。
# 記号と色は1つ目の元の路線のものを使います。元の路線のうちDROPにあるものは、作り直した後に除きます。
SECTIONS = {
    "JR中央線快速": [("JR中央線快速", "東京", "高尾")],
    "JR中央本線": [("JR中央本線", "高尾", "大月")],
    "JR東海道線": [("JR東海道線", None, "熱海")],
    "JR湘南新宿ライン": [("JR湘南新宿ライン(宇都宮線・横須賀線)", None, None)],
    "JR横須賀線": [("JR横須賀・総武快速線", None, "東京")],
    "JR総武快速線": [("JR横須賀・総武快速線", "東京", None)],
    "JR湘南新宿ライン(高崎線)": [("JR湘南新宿ライン(高崎線・東海道線)", "大宮", "高崎")],
    "JR湘南新宿ライン(東海道線)": [("JR湘南新宿ライン(高崎線・東海道線)", None, "大船")],
    "JR武蔵野線": [("JR武蔵野線", None, "西船橋")],
    "JR京葉線(西船橋〜市川塩浜)": [("JR武蔵野線(東京方面)", "西船橋", ">JR京葉線", 8)],
    "JR京葉線(西船橋〜南船橋)": [("JR武蔵野線(南船橋方面)", "西船橋", ">JR京葉線", 8)],
    "東京メトロ千代田線": [("東京メトロ千代田線", "代々木上原", "綾瀬")],
    "東京メトロ千代田線北綾瀬支線": [("東京メトロ千代田線", "綾瀬", "北綾瀬")],
    "JR川越線(埼京・川越線)": [("JR川越線", "大宮", "川越")],
    "JR川越線(八高・川越線)": [("JR川越線", "川越", "高麗川")],
    "JR宇都宮線": [("JR宇都宮線", "東京", "宇都宮")],
    "JR高崎線": [("JR宇都宮線", "東京", "大宮"), ("JR高崎線", "大宮", "倉賀野"), ("JR八高北線", "倉賀野", "高崎")],
    "JR常磐線": [("JR常磐線", "取手", "水戸")],
    "JR内房線": [("JR内房線", "蘇我", "君津"), ("JR内房線(君津以南)", "君津", None)],
    "JR成田線": [("JR成田線(空港)", "千葉", "佐倉"), ("JR成田線", "佐倉", None)],
    "JR成田線空港支線": [("JR成田線(空港)", "成田", None)],
    "西武池袋線": [("西武池袋線", None, "飯能"), ("西武池袋線(飯能以西)", "飯能", None)],
    "東海道新幹線": [("東海道新幹線", "東京", "熱海")],
    "東北新幹線": [("東北新幹線", "東京", "宇都宮")],
    "上越新幹線": [("東北新幹線", "東京", "大宮"), ("上越・北陸新幹線", "大宮", "高崎")],
    "北陸新幹線": [("東北新幹線", "東京", "大宮"), ("上越・北陸新幹線", "大宮", "高崎")],
    "東武伊勢崎線(押上〜曳舟)": [("東武伊勢崎線(押上〜曳舟)", "押上", ">東武伊勢崎線(東武スカイツリーライン)")],
    "京成成田空港線(成田スカイアクセス線)": [("京成成田空港線(成田スカイアクセス線)", "京成高砂", None)],
    "京急本線": [("京急線快特(三崎口)", "泉岳寺", "品川"), ("京急本線", "品川", None)],
    "京急久里浜線": [("京急線快特(三崎口)", "堀ノ内", None)],
    "相鉄・JR直通線": [("相鉄・JR直通線", "羽沢横浜国大", "武蔵小杉")],
    "JR伊東線": [("JR伊東線", "熱海", "伊東")],
    "東武小泉線(東小泉〜太田)": [("東武小泉線(東小泉〜太田)", "東小泉", "太田")],
    "箱根登山鉄道": [("箱根登山鉄道(小田原〜箱根湯本)", None, "箱根湯本"), ("箱根登山鉄道(箱根湯本〜強羅)", "箱根湯本", None)],
}
# 元の路線と違う記号と色を使う、区切った路線です。
MARKS = {"JR川越線(八高・川越線)": ("JW", 0xA8A39D), "上越新幹線": ("", 0xF15A22), "北陸新幹線": ("", 0xF15A22)}
DROP = {"JR川越線", "上越・北陸新幹線", "JR武蔵野線(東京方面)", "JR武蔵野線(南船橋方面)", "JR湘南新宿ライン(高崎線・東海道線)", "JR湘南新宿ライン(宇都宮線・横須賀線)", "京急線快特(三崎口)",
        "JR横須賀・総武快速線", "JR内房線(君津以南)", "JR成田線(空港)", "西武池袋線(飯能以西)",
        "箱根登山鉄道(小田原〜箱根湯本)", "箱根登山鉄道(箱根湯本〜強羅)"}
# 1つの路線の枝として扱う線と、その路線です。枝は一覧に出さず、路線と一緒に加えます。
BRANCHES = {
    "JR湘南新宿ライン(高崎線)": "JR湘南新宿ライン", "JR湘南新宿ライン(東海道線)": "JR湘南新宿ライン", "JR青梅線(短絡線)": "JR青梅線",
    "JR京葉線(西船橋〜市川塩浜)": "JR京葉線", "JR京葉線(西船橋〜南船橋)": "JR京葉線", "東武伊勢崎線(押上〜曳舟)": "東武伊勢崎線(東武スカイツリーライン)",
    "東武小泉線(東小泉〜太田)": "東武小泉線",
    "JR武蔵野線大宮支線": "JR武蔵野線", "JR武蔵野線西浦和支線": "JR武蔵野線", "JR武蔵野線国立支線": "JR武蔵野線",
}
# 路線の記号と違う記号の駅番号も使う路線です。記号のない路線は、ここにあるものだけ番号を付けます。
PREFIXES = {
    "JR総武本線": "JO", "JR成田線": "JO", "JR成田線空港支線": "JO", "JR常磐線": "JJ", "東京メトロ丸ノ内支線": "Mb M", "京成成田空港線(成田スカイアクセス線)": "HS KS", "北総鉄道北総線": "HS KS",
    "JR京葉線(西船橋〜市川塩浜)": "JE JM", "JR京葉線(西船橋〜南船橋)": "JE JM", "京急本線": "KK A", "相鉄・JR直通線": "SO JS", "小田急江ノ島線": "OE OH", "小田急多摩線": "OT OH",
    "東武伊勢崎線": "TI TS", "東武日光線": "TN TS", "千葉都市モノレール1号線": "CM", "千葉都市モノレール2号線": "CM", "金沢シーサイドライン": "-", "芝山鉄道": "SR KS",
}
# 元データが欠けているか、ほかの元データと食い違う駅番号です。連番の検査(check_codes)で見つけました。
CODES = {
    "荻窪": "JC09", "御嶽": "JC69", "蘇我": "JE18", "大崎": "JS17", "矢部": "JH26", "富士岡": "CB12", "東銀座": "H10", "西葛西": "T16", "葛西": "T17", "妙典": "T21", "森下": "S11", "練馬春日町": "E37",
    "町屋駅前": "SA06", "荒川区役所前": "SA03", "多摩センター": "TT01", "二子玉川": "DT07", "溝の口": "OM16", "狭山ヶ丘": "SI20", "仏子": "SI24", "元加治": "SI25", "高麗": "SI28", "武蔵横手": "SI29",
    "東吾野": "SI30", "吾野": "SI31", "西吾野": "SI32", "正丸": "SI33", "芦ヶ久保": "SI34", "横瀬": "SI35", "西武秩父": "SI36", "上今市": "TN24", "大宮": "NS01", "流山": "RN06", "大手町": "Z08", "竜舞": "TI47",
}
# 停まらない列車のデータを使っているため、抜けている駅です。
STOPS = {
    "小田急小田原線": ["千歳船橋", "祖師ヶ谷大蔵", "喜多見", "狛江", "和泉多摩川"], "東武伊勢崎線(東武スカイツリーライン)": ["北千住"], "西武秩父線": ["芦ヶ久保"],
    "JR湘南新宿ライン(宇都宮線・横須賀線)": ["栗橋"], "JR成田線": ["久住", "香取"], "JR総武本線": ["干潟", "旭", "飯岡", "倉橋", "猿田", "松岸"],
    "JR日光線": ["日光"], "真岡鐵道": ["茂木"], "わたらせ渓谷鐵道": ["下新田", "大間々"],
    "銚子電鉄": ["銚子", "仲ノ町", "観音", "本銚子", "笠上黒生", "西海鹿島", "君ヶ浜", "犬吠"],
    "秩父鉄道": "西羽生 新郷 東行田 持田 石原 ひろせ野鳥の森 大麻生 明戸 武川 永田 小前田 桜沢 寄居 波久礼 樋口 野上 長瀞 上長瀞 親鼻 皆野 和銅黒谷 大野原 秩父 影森 浦山口 武州中川 武州日野 白久 三峰口".split(),
    "宇都宮ライトレール宇都宮芳賀ライトレール線(ライトライン)": "宇都宮駅東口 東宿郷 駅東公園前 峰 陽東3丁目 宇都宮大学陽東キャンパス 平石 平石中央小学校前 飛山城跡 清陵高校前 清原地区市民センター前 グリーンスタジアム前 ゆいの杜西 ゆいの杜中央 ゆいの杜東 芳賀台 芳賀町工業団地管理センター前 かしの森公園前 芳賀・高根沢工業団地".split(),
}
# 旅客駅ではないため、除く駅です。信号場も除きます。
SKIP = {"武州原谷"}
# 元データの誤記と、長音の記号が抜けている英語名の直しです。(ふりがな, ローマ字)の順で、Noneは直しません。
READINGS = {
    "高崎": ("たかさき", None), "下井草": ("しもいぐさ", None), "西武球場前": ("せいぶきゅうじょうまえ", None), "新宿": (None, "Shinjuku"), "飯倉": (None, "Iigura"), "相武台下": (None, "Sōbudaishita"), "相武台前": (None, "Sōbudai-mae"),
    "獨協大学前": (None, "Dokkyōdaigakumae〈Sōka-Matsubara〉"), "大宮公園": (None, "Ōmiya-Kōen"), "本庄早稲田": (None, "Honjō-Waseda"), "天王洲アイル": (None, "Tennōzu Isle"),
    "モノレール浜松町": (None, "Monorail Hamamatsuchō"), "流通センター": (None, "Ryūtsū Center"), "産業振興センター": (None, "Sangyōshinkō Center"),
    "網代": ("あじろ", None), "小田林": ("おたばやし", None), "笠上黒生": ("かさがみくろはえ", None), "武州中川": (None, "Bushū-Nakagawa"), "武州日野": (None, "Bushū-Hino"), "東武宇都宮": (None, "Tōbu-Utsunomiya"), "三つ峠": (None, "Mitsutōge"),
    "京王多摩センター": (None, "Keiō-tama-center"), "小田急多摩センター": (None, "Odakyū Tama Center"),
}
# 新宿は路線ごとに番号が違うため、路線名も指定します。
LINE_CODES = {("都営大江戸線", "新宿"): "E27"}
# 駅番号が元データにない路線です。路線, 記号, 始めの番号, 駅の順です。
# COはJR東日本が初狩のCO33から先に付けている番号を、高尾まで続けたものです。JWとJGは公式の資料で確かめられておらず、https://cross-hatch.wixsite.com/numbering の一覧に合わせています。
for _line, _symbol, _first, _names in (
    ("JR中央本線", "CO", 24, "高尾 相模湖 藤野 上野原 四方津 梁川 鳥沢 猿橋 大月"),
    ("JR八高南線", "JW", 1, "八王子 北八王子 小宮 拝島 東福生 箱根ヶ崎 金子 東飯能 高麗川"),
    ("JR川越線(八高・川越線)", "JW", 9, "高麗川 武蔵高萩 笠幡 的場 西川越 川越"),
    ("JR相模線", "JG", 11, "茅ヶ崎 北茅ヶ崎 香川 寒川 宮山 倉見 門沢橋 社家 厚木 海老名 入谷 相武台下 下溝 原当麻 番田 上溝 南橋本 橋本"),
    ("秩父鉄道", "CR", 1, "羽生 西羽生 新郷 武州荒木 東行田 行田市 持田 ソシオ流通センター 熊谷 上熊谷 石原 ひろせ野鳥の森 大麻生 明戸 武川 永田 ふかや花園 小前田 桜沢 寄居 波久礼 樋口 野上 長瀞 上長瀞 親鼻 皆野 和銅黒谷 大野原 秩父 御花畑 影森 浦山口 武州中川 武州日野 白久 三峰口"),
    ("富士急行線", "FJ", 1, "大月 上大月 田野倉 禾生 赤坂 都留市 谷村町 都留文科大学前 十日市場 東桂 三つ峠 寿 葭池温泉前 下吉田 月江寺 富士山 富士急ハイランド 河口湖"),
):
    LINE_CODES.update({(_line, _name): "%s%02d" % (_symbol, _first + _index) for _index, _name in enumerate(_names.split())})
# 列車の経路が元データにない線路です。範囲(南, 西, 北, 東)の線路から、駅と終わりの位置を結ぶ一番短い経路を求めます。
# 名前, 記号, 色, 範囲, 始点の駅のある路線, 始点の駅, 経路を探す終わりの位置, 合流する路線, 合流したとみなす間隔(m)
LINKS = [
    ("JR武蔵野線大宮支線", "JM", "F15A22", (35.83, 139.60, 35.90, 139.67), "JR武蔵野線", "武蔵浦和", (35.8868, 139.6378), "JR湘南新宿ライン(宇都宮線・横須賀線)", 12),
    ("JR武蔵野線西浦和支線", "JM", "F15A22", (35.83, 139.60, 35.90, 139.67), "JR武蔵野線", "西浦和", (35.8868, 139.6378), "JR武蔵野線大宮支線", 8),
    ("JR武蔵野線国立支線", "JM", "F15A22", (35.69, 139.43, 35.75, 139.49), "JR中央線快速", "国立", (35.7312, 139.4707), "JR武蔵野線", 8),
    ("JR東海道貨物線", "", "F68B1E", (35.39, 139.53, 35.50, 139.62), "相鉄・JR直通線", "羽沢横浜国大", (35.4304, 139.5567), "JR横須賀・総武快速線", 12),
]
SOUTH, WEST, NORTH, EAST = 34.90, 138.70, 36.80, 140.90
OUTPUT = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources/assets/clientfeatures/xaero/kanto_routes.bin"


def meters(a, b):
    return math.hypot((a[0] - b[0]) * 111000, (a[1] - b[1]) * 111320 * math.cos(math.radians(a[0])))


def fetch(ids):
    box = f"{SOUTH},{WEST},{NORTH},{EAST}"
    return download(f"[out:json][timeout:600];relation(id:{','.join(map(str, ids))})->.r;.r out geom({box});node(r.r);out body;")


def tracks(box):
    return download(f"[out:json][timeout:180];way[railway=rail][!service]({','.join(map(str, box))});out geom;")["elements"]


def shortest(ways, start, end):
    """線路をたどる一番短い経路です。分岐器で折り返す経路は、向きの変わり方で除きます。"""
    graph = collections.defaultdict(set)
    for way in ways:
        points = [(p["lat"], p["lon"]) for p in way["geometry"]]
        for a, b in zip(points, points[1:]):
            graph[a].add(b); graph[b].add(a)
    queue = [(meters(p, start) * 3, p, None, None) for p in sorted(graph, key=lambda p: meters(p, start))[:12]]
    heapq.heapify(queue)
    done = {}
    while queue:
        distance, point, before, origin = heapq.heappop(queue)
        state = (point, before)
        if state in done:
            continue
        done[state] = origin
        if meters(point, end) < 30:
            result = []
            while state:
                result.append(state[0]); state = done[state]
            return result[::-1]
        for following in graph[point]:
            if before:
                ax, ay, bx, by = point[0] - before[0], (point[1] - before[1]) * .81, following[0] - point[0], (following[1] - point[1]) * .81
                if ax * bx + ay * by < .8 * math.hypot(ax, ay) * math.hypot(bx, by):
                    continue
            if (following, point) not in done:
                heapq.heappush(queue, (distance + meters(point, following), following, point, state))
    raise SystemExit(f"経路が見つかりません: {start} {end}")


def download(query):
    for wait in (0, 60, 120, 240):
        time.sleep(wait)
        try:
            request = urllib.request.Request("https://overpass-api.de/api/interpreter", urllib.parse.urlencode({"data": query}).encode(), {"User-Agent": "rail-route-data/1.0"})
            with urllib.request.urlopen(request, timeout=600) as response:
                return json.load(response)
        except urllib.error.HTTPError as error:
            print("retry:", error, file=sys.stderr)
    raise SystemExit("路線データを取得できませんでした")


def path(relation):
    """線路の並びを、端がつながる向きに揃えて、途切れない折れ線ごとにまとめます。"""
    ways = []
    for member in relation["members"]:
        if member["type"] != "way" or "platform" in member["role"] or not member.get("geometry"):
            continue
        points = [(p["lat"], p["lon"]) for p in member["geometry"] if p]
        if len(points) > 1:
            ways.append(points)
    parts = []
    for index, way in enumerate(ways):
        if parts and meters(parts[-1][-1], way[0]) < 1:
            parts[-1].extend(way[1:])
        elif parts and meters(parts[-1][-1], way[-1]) < 1:
            parts[-1].extend(way[-2::-1])
        else:
            following = ways[index + 1] if index + 1 < len(ways) else None
            if following and min(meters(way[0], following[0]), meters(way[0], following[-1])) < 1 and min(meters(way[-1], following[0]), meters(way[-1], following[-1])) >= 1:
                way = way[::-1]
            parts.append(list(way))
    return parts


def without_loops(parts, stops):
    """すれ違い用の線路を除きます。両端の駅に一番近い線路の端を、折り返さずに結ぶ一番短い経路です。"""
    ends = [end for part in parts for end in (part[0], part[-1])]
    start, end = (min(ends, key=lambda point: meters(point, stop)) for stop in stops)
    return [shortest([{"geometry": [{"lat": p[0], "lon": p[1]} for p in part]} for part in parts], start, end)]


def join(parts):
    """複数の部分に分かれた線を、近い端同士でつなぎます。"""
    result = parts.pop(0)
    while parts:
        best = min(((meters(result[-1], p[0]), i, 1) for i, p in enumerate(parts)), default=None)
        for i, p in enumerate(parts):
            for distance, side in ((meters(result[-1], p[-1]), -1), (meters(result[0], p[-1]), 2), (meters(result[0], p[0]), -2)):
                if distance < best[0]:
                    best = (distance, i, side)
        distance, i, side = best
        part = parts.pop(i)
        if distance > 1500:
            print("   離れた部分を除外: %.0f m, %d点" % (distance, len(part)))
            continue
        if distance > 30:
            print("   すき間: %.0f m" % distance)
        result = result + part[::side] if abs(side) == 1 else (part if side == 2 else part[::-1]) + result
    return result


def simplify(points, tolerance=0.4):
    keep = {0, len(points) - 1}
    stack = [(0, len(points) - 1)]
    cos = math.cos(math.radians(points[0][0]))
    flat = [(p[1] * 111320 * cos, p[0] * 111000) for p in points]
    while stack:
        a, b = stack.pop()
        if b - a < 2:
            continue
        ax, ay = flat[a]; dx, dy = flat[b][0] - ax, flat[b][1] - ay; square = dx * dx + dy * dy
        worst, at = 0, a
        for i in range(a + 1, b):
            px, py = flat[i][0] - ax, flat[i][1] - ay
            t = max(0, min(1, (px * dx + py * dy) / square)) if square else 0
            distance = math.hypot(px - t * dx, py - t * dy)
            if distance > worst:
                worst, at = distance, i
        if worst > tolerance:
            keep.add(at); stack += [(a, at), (at, b)]
    return [points[i] for i in sorted(keep)]


def station_name(tags):
    name = tags.get("name:ja") or tags.get("name") or ""
    name = name.split(" (")[0].split("〈")[0].strip()
    # 乗り場の番号が付いた名前から、番号を外します。
    name = re.sub(r"\d+([.,・]\d+)*$", "", name)
    return name[:-1] if name.endswith("駅") else name


def project(points, stop):
    """駅から線までの距離と、一番近い線の上の位置です。"""
    best = None
    travelled = 0
    cos = math.cos(math.radians(stop[0]))
    for a, b in zip(points, points[1:]):
        ax, ay = (a[1] - stop[1]) * 111320 * cos, (a[0] - stop[0]) * 111000
        bx, by = (b[1] - stop[1]) * 111320 * cos, (b[0] - stop[0]) * 111000
        dx, dy = bx - ax, by - ay
        length = math.hypot(dx, dy)
        t = max(0, min(1, -(ax * dx + ay * dy) / length ** 2)) if length else 0
        # 区切りの位置がbetweenとずれないよう、道のりは同じ測り方にします。
        step = meters(a, b)
        at = travelled + step * t
        distance = math.hypot(ax + dx * t, ay + dy * t)
        if best is None or distance < best[0] - 0.01:
            best = (distance, at)
        travelled += step
    return best


def stations(relation, nodes):
    result = []
    for member in relation["members"]:
        if member["type"] != "node" or "platform" in member["role"]:
            continue
        node = nodes.get(member["ref"])
        label = station_name(node.get("tags", {})) if node else ""
        if label and label not in SKIP and not label.endswith("信号場") and SOUTH < node["lat"] < NORTH and WEST < node["lon"] < EAST and (not result or result[-1][0] != label):
            result.append((label, (node["lat"], node["lon"])))
    return result


def between(points, start, end):
    """始点からの道のりがstartからendまでの部分です。"""
    result, travelled = [], 0
    for a, b in zip(points, points[1:]):
        length = meters(a, b)
        low, high = max(start, travelled), min(end, travelled + length)
        if length and low < high:
            for at in (low, high):
                t = (at - travelled) / length
                point = (a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)
                if not result or result[-1] != point:
                    result.append(point)
        travelled += length
    return result


def section(entries, source, start, end, near=1):
    """路線を駅で区切ります。区切りの駅は両方の路線に残します。"""
    points, stops = entries[source][3:]
    total = sum(meters(a, b) for a, b in zip(points, points[1:]))
    places = {label: project(points, position)[1] for label, position in stops}
    low = places[start] if start else 0
    joined = None
    if end and end.startswith(">"):
        # 合流した後の100 mが、相手の線路と同じ所を通る位置を探します。複線の反対側の線路へ合流するときは、nearを広げます。
        other, high = entries[end[1:]][3], low
        while any(project(other, between(points, high + ahead, high + ahead + 1)[0])[0] > near for ahead in range(0, 101, 10)):
            high += 5
        joined = nearest(other, between(points, high, high + 1)[0])
    else:
        high = places[end] if end else total
    assert low < high, (source, start, end)
    part, stops = between(points, low, high), [stop for stop in stops if low - 1 <= places[stop[0]] <= high + 1]
    if joined:
        print("%s: %sへ %.1f m寄せて合流" % (source, end[1:], meters(part[-1], joined)))
        part.append(joined)
        if len(stops) < 2:
            stops.append(("", joined))
    return part, stops


def nearest(points, position):
    """線の上の、一番近い点です。"""
    at = project(points, position)[1]
    return between(points, max(0, at - 0.01), at + 0.01)[0]


def rearrange(entries):
    made = {}
    for name, sources in SECTIONS.items():
        points, stops = [], []
        for source in sources:
            part, names = section(entries, *source)
            if points:
                print("%s: つなぎ目 %.1f m" % (name, meters(points[-1], part[0])))
            points += part
            stops += [stop for stop in names if stop[0] not in {label for label, _ in stops}]
        symbol, color = MARKS.get(name, entries[sources[0][0]][:2])
        made[name] = (symbol, color, False, points, stops)
    result = {}
    for name, entry in entries.items():
        # 分けた路線は、元の路線の位置に並べます。
        for new, sources in SECTIONS.items():
            if sources[0][0] == name or new == name:
                result.setdefault(new, made[new])
        if name not in DROP:
            result.setdefault(name, entry)
    return result


def tidy(name):
    """会社で表記の違う「ケ」を揃えます。"""
    return name.replace("ケ", "ヶ")


def hiragana(text):
    return "".join(chr(ord(c) - 96) if "ァ" <= c <= "ヴ" else c for c in text)


def directory(data):
    """駅名ごとに、位置・ふりがな・英語名・長音付きローマ字と、駅番号の候補を集めます。"""
    places, codes = collections.defaultdict(list), collections.defaultdict(collections.Counter)
    for element in data["elements"] + data["stations"]:
        tags = element.get("tags", {})
        name = tidy(station_name(tags)) if element["type"] != "relation" else ""
        center = element.get("center", element)
        if not name or "lat" not in center:
            continue
        kana = re.sub(r"[\s　]|\(.*|えき$", "", tags.get("name:ja-Hira") or tags.get("name:ja_kana") or "")
        kana = hiragana(kana)
        english = re.sub(r"\s*(\(.*|Station$|Sta\.$)", "", tags.get("name:en") or "").strip()
        places[name].append(((center["lat"], center["lon"]), kana if re.fullmatch("[ぁ-ゖー・0-9０-９]+", kana) else "", english, tags.get("name:ja-Latn") or tags.get("name:ja_rm") or ""))
        for code in re.split(r"[;,、/ ・]+", (tags.get("ref") or "") + ";" + (tags.get("loc_ref") or "")):
            code = code.replace("-", "")
            if re.fullmatch(r"[A-Za-z]*\d{1,2}", code):
                codes[name][code] += 2
    for name, code in data["codes"]:
        code = re.sub(r"[-\s]", "", code)
        if re.fullmatch(r"[A-Za-z]*\d{1,2}", code):
            codes[tidy(re.sub("(駅|停留場)$", "", name))][code] += 1
    readings = {tidy(re.sub("(駅|停留場)$", "", name)): (hiragana(re.sub("(えき|ていりゅうじょう)$", "", kana)), re.sub(r"\s*(Station|Stop|stop)$", "", english)) for name, english, kana in data["readings"]}
    return places, codes, readings


KANA = dict(zip("あいうえおかきくけこさしすせそたちつてとなにぬねのはひふへほまみむめもやゆよらりるれろわをんがぎぐげござじずぜぞだぢづでどばびぶべぼぱぴぷぺぽゔ",
    "a i u e o ka ki ku ke ko sa shi su se so ta chi tsu te to na ni nu ne no ha hi fu he ho ma mi mu me mo ya yu yo ra ri ru re ro wa o n ga gi gu ge go za ji zu ze zo da ji zu de do ba bi bu be bo pa pi pu pe po vu".split()))
LONG = {"ā": "a", "ī": "i", "ū": "u", "ē": "e", "ō": "o", "â": "a", "î": "i", "û": "u", "ê": "e", "ô": "o"}


def spell(kana):
    """ひらがなをヘボン式にします。伸ばす「う」「お」は長音にします。"""
    result = ""
    for i, c in enumerate(kana):
        if c in "ゃゅょ" and result.endswith("i"):
            stem = result[:-1]
            result = stem + ("" if stem.endswith(("sh", "ch", "j")) else "y") + {"ゃ": "a", "ゅ": "u", "ょ": "o"}[c]
        elif c in "ぁぃぅぇぉ":
            result = result[:-1] + KANA[chr(ord(c) + 1)]
        elif c == "っ":
            following = KANA.get(kana[i + 1], "") if i + 1 < len(kana) else ""
            result += "t" if following.startswith("ch") else following[:1]
        elif c == "ー" or c == "う" and result.endswith(("o", "u")) or c == "お" and result.endswith("o"):
            result = result[:-1] + {"a": "ā", "i": "i", "u": "ū", "e": "ē", "o": "ō"}.get(result[-1:], result[-1:])
        else:
            result += KANA.get(c, "?")
    return result


def plain(text):
    return "".join(LONG.get(c, c) for c in text.lower() if c.isalpha() or c in LONG)


def lengthen(english, spelled):
    """駅名標と同じ英語の表記に、読みが同じときだけ長音の記号を付けます。"""
    spelled = re.sub("n(?=[bmp])", "m", spelled) if re.search("m[bmp]", english.lower()) else spelled
    marks = [c for c in spelled.lower() if c.isalpha()]
    if "".join(LONG.get(c, c) for c in marks) != plain(english):
        return english
    result, at = "", 0
    for c in english:
        if c.isalpha():
            result += (marks[at].upper() if c.isupper() else marks[at]) if marks[at] in "āīūēō" else c
            at += 1
        else:
            result += c
    return result


def describe(line, symbol, stops, known):
    """駅ごとの番号・ふりがな・ローマ字です。"""
    places, codes, readings = known
    prefixes = PREFIXES.get(line, symbol).split()
    result = []
    for label, position in stops:
        name = tidy(label)
        if not label:
            result.append(("", "", "")); continue
        code = ""
        for prefix in prefixes:
            prefix = prefix.strip("-")
            fixed = LINE_CODES.get((line, name)) or CODES.get(label, "")
            found = [(count, value) for value, count in codes[name].items() if re.sub(r"\d", "", value) == prefix]
            if re.sub(r"\d", "", fixed) == prefix and fixed:
                code = fixed
            elif found and prefix:
                code = max(found)[1]
            elif found and line == "金沢シーサイドライン":
                # 乗り場の番号と区別するため、駅番号だけの元データを使います。
                numbers = [re.sub(r"\D", "", value) for owner, value in SEASIDE.items() if owner == label]
                code = numbers[0] if numbers else ""
            if code:
                break
        near = sorted((meters(each[0], position), each) for each in places.get(name, []))
        near = [each for distance, each in near if distance < 1500]
        kana = next((each[1] for each in near if each[1]), "") or readings.get(name, ("", ""))[0]
        english = next((each[2] for each in near if each[2]), "") or readings.get(name, ("", ""))[1]
        latin = next((each[3] for each in near if each[3] and plain(each[3]) == plain(english)), "")
        roman = lengthen(english, latin) if any(c in LONG for c in latin.lower()) else lengthen(english, spell(kana))
        fixed = READINGS.get(label, (None, None))
        kana, roman = fixed[0] or kana, fixed[1] or roman
        result.append((code, kana, roman))
    return result


SEASIDE = {name: str(14 - i) for i, name in enumerate("金沢八景 野島公園 海の公園南口 海の公園柴口 八景島 市大医学部 福浦 産業振興センター 幸浦 並木中央 並木北 鳥浜 南部市場 新杉田".split())}


def check_codes(line, stops, signs):
    """番号の飛びと重なり、読みの抜けを表示します。"""
    numbers = [(sign[0], label) for (label, _), sign in zip(stops, signs) if sign[0]]
    odd = []
    for (a, _), (b, label) in zip(numbers, numbers[1:]):
        if re.sub(r"\d", "", a) == re.sub(r"\d", "", b) and abs(int(re.sub(r"\D", "", a)) - int(re.sub(r"\D", "", b))) != 1:
            odd.append(f"{a}→{b} {label}")
    lacking = [label for (label, _), sign in zip(stops, signs) if label and not (sign[1] and sign[2])]
    uncoded = [label for (label, _), sign in zip(stops, signs) if label and not sign[0]] if numbers else []
    for (label, _), sign in zip(stops, signs):
        # 英語の部分がある駅名は、目で確かめます。
        if plain(spell(sign[1])) != plain(sign[2]) and plain(re.sub("n(?=[bmp])", "m", spell(sign[1]))) != plain(sign[2]):
            print("  読みとローマ字の違い:", label, sign[1], sign[2])
    if odd or lacking or uncoded:
        print("  確認:", line, "番号の飛び", odd, "読みなし", lacking, "番号なし", uncoded)


def sparql(query):
    request = urllib.request.Request("https://query.wikidata.org/sparql", urllib.parse.urlencode({"query": query}).encode(), {"User-Agent": "rail-route-data/1.0", "Accept": "text/csv"})
    with urllib.request.urlopen(request, timeout=120) as response:
        return list(csv.reader(response.read().decode("utf-8").splitlines()))[1:]


AREA = ('SERVICE wikibase:box { ?s wdt:P625 ?c. bd:serviceParam wikibase:cornerSouthWest "Point(138.7 34.8)"^^geo:wktLiteral. '
        'bd:serviceParam wikibase:cornerNorthEast "Point(141.0 36.9)"^^geo:wktLiteral. } ?s rdfs:label ?ja. FILTER(LANG(?ja)="ja")')


def names(data):
    """駅番号と読みの元データです。OpenStreetMapにないものは、Wikidata(CC0)で補います。"""
    if "stations" not in data:
        data["stations"] = download('[out:json][timeout:300];(nwr[railway~"^(station|halt|stop|tram_stop)$"](34.8,138.7,36.9,141.0););out tags center;')["elements"]
    if "codes" not in data:
        data["codes"] = sparql("SELECT DISTINCT ?ja ?code WHERE { %s ?s wdt:P296 ?code. }" % AREA)
        data["readings"] = sparql('SELECT DISTINCT ?ja ?en ?kana WHERE { %s ?s wdt:P1814 ?kana. OPTIONAL { ?s rdfs:label ?en. FILTER(LANG(?en)="en") } }' % AREA)


def varint(out, value):
    value = value << 1 if value >= 0 else (-value << 1) - 1
    while value > 127:
        out.append(value & 127 | 128); value >>= 7
    out.append(value)


def text(out, value):
    data = value.encode("utf-8"); out += struct.pack(">H", len(data)) + data


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--cache", type=pathlib.Path)
    options = parser.parse_args()
    table = [line.split("|") for line in ROUTES.strip().splitlines()]
    if options.cache and options.cache.exists():
        data = json.loads(options.cache.read_text("utf-8"))
        # 後から加えた路線だけを取得します。
        known = {element["id"] for element in data["elements"] if element["type"] == "relation"}
        added = [int(row[3]) for row in table if int(row[3]) not in known]
        if added:
            data["elements"] += fetch(added)["elements"]
            options.cache.write_text(json.dumps(data), "utf-8")
    else:
        data = fetch([int(row[3]) for row in table])
        if options.cache:
            options.cache.write_text(json.dumps(data), "utf-8")
    missing = [link for link in LINKS if link[0] not in data.setdefault("links", {})]
    for link in missing:
        data["links"][link[0]] = tracks(link[3])
    if missing and options.cache:
        options.cache.write_text(json.dumps(data), "utf-8")
    if "stations" not in data or "codes" not in data:
        names(data)
        if options.cache:
            options.cache.write_text(json.dumps(data), "utf-8")
    signboards = directory(data)
    relations = {e["id"]: e for e in data["elements"] if e["type"] == "relation"}
    nodes = {e["id"]: e for e in data["elements"] if e["type"] == "node"}
    entries = {}
    for row in table:
        name, symbol, color, number = row[:4]
        loop = row[4:] == ["1"]
        relation = relations[int(number)]
        stops = stations(relation, nodes)
        parts = path(relation)
        if row[4:] == ["2"]:
            parts = [max(parts, key=lambda part: sum(meters(a, b) for a, b in zip(part, part[1:])))]
        if row[4:] and " " in row[4]:
            middle = parts[0][0]
            parts = without_loops(parts, [min((place[0] for place in signboards[0][label]), key=lambda position: meters(position, middle)) for label in row[4].split()])
        points = join(parts)
        if len(stops) > 1 and not loop and project(points, stops[0][1])[1] > project(points, stops[-1][1])[1]:
            points.reverse()
        # 反対方向の列車のデータにだけある駅を補います。
        for other in relations.values():
            a, b = relation["tags"], other["tags"]
            if other is not relation and a.get("from") and a.get("ref") == b.get("ref") and a["from"] == b.get("to") and a.get("to") == b.get("from") and a.get("service") == b.get("service"):
                if len(stations(other, nodes)) > len(stops) * 1.3:
                    continue
                known = {label for label, _ in stops}
                extra = [stop for stop in stations(other, nodes) if stop[0] not in known and project(points, stop[1])[0] < 100]
                if extra:
                    print(f"{name}: 補った駅 " + ", ".join(label for label, _ in extra))
                stops += extra
                break
        for label in STOPS.get(name, []):
            distance, position = min((project(points, place[0])[0], place[0]) for place in signboards[0][tidy(label)])
            print(f"{name}: 補った駅 {label} 線から {distance:.0f} m")
            stops.append((label, nearest(points, position)))
        # 登録の順が崩れている路線があるため、線の上の位置で並べます。
        placed = sorted((project(points, position)[1], label, position) for label, position in stops if project(points, position)[0] < 100)
        stops = []
        for _, label, position in placed:
            if not stops or tidy(stops[-1][0]) != tidy(label):
                stops.append((label, position))
        print(f"{name}: {len(stops)}駅")
        if loop and stops and stops[0][0] == stops[-1][0]:
            stops.pop()
        entries[name] = (symbol, int(color, 16), loop, points, stops)
    for name, symbol, color, _, source, station, end, joined, near in LINKS:
        position = dict(entries[source][4])[station]
        entries[name] = (symbol, int(color, 16), False, shortest(data["links"][name], position, end), [(station, position)])
        entries[name] = entries[name][:3] + section(entries, name, station, ">" + joined, near)
    entries = rearrange(entries)
    out = bytearray()
    out += struct.pack(">i", 2); text(out, data["osm3s"]["timestamp_osm_base"][:10]); out += struct.pack(">H", len(entries))
    for name, (symbol, color, loop, points, stops) in entries.items():
        points = simplify(points)
        text(out, name); text(out, BRANCHES.get(name, "")); text(out, symbol); out += struct.pack(">i?", color, loop)
        varint(out, len(points))
        previous = (0, 0)
        for point in points:
            current = (round(point[0] * 1e6), round(point[1] * 1e6))
            varint(out, current[0] - previous[0]); varint(out, current[1] - previous[1]); previous = current
        signs = describe(name, symbol, stops, signboards)
        check_codes(name, stops, signs)
        varint(out, len(stops))
        for (label, position), sign in zip(stops, signs):
            text(out, label); varint(out, round(position[0] * 1e6)); varint(out, round(position[1] * 1e6))
            for value in sign:
                text(out, value)
        print(name, "%d駅" % len(stops), stops[0][0] if stops else "-", "→", stops[-1][0] if stops else "-", "%.1f km, %d点" % (sum(meters(a, b) for a, b in zip(points, points[1:])) / 1000, len(points)))
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.write_bytes(gzip.compress(bytes(out), 9, mtime=0))
    print(OUTPUT, OUTPUT.stat().st_size, "bytes")


if __name__ == "__main__":
    main()
