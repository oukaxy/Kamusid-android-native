package com.example.util

data class DictionaryWord(
    val code: String,
    val word: String,
    val syllable: String,
    val partOfSpeech: String,
    val definition: String,
    val example: String
)

object DictionaryDisguise {

    // Curated high-priority entries
    private val curatedWords = mapOf(
        "0001" to DictionaryWord("0001", "abadi", "• a·ba·di •", "adjektiva", "Kekal; turun-temurun; tidak berkesudahan.", "\"Kasih sayang seorang ibu abadi sepanjang masa.\""),
        "0002" to DictionaryWord("0002", "adab", "• a·dab •", "nomina", "Kehalusan dan kebaikan budi pekerti; kesopanan; akhlak.", "\"Pendidikan bertujuan menanamkan adab dan ilmu.\""),
        "0003" to DictionaryWord("0003", "afeksi", "• a·fek·si •", "nomina", "Rasa kasih sayang; perasaan dan emosi yang lembut.", "\"Kehangatan keluarga memberikan afeksi yang mendalam.\""),
        "0004" to DictionaryWord("0004", "anitya", "• a·nit·ya •", "adjektiva", "Tidak kekal; fana; senantiasa berubah seiring waktu.", "\"Segala sesuatu di alam semesta ini bersifat anitya.\""),
        "0005" to DictionaryWord("0005", "asmaraloka", "• as·ma·ra·lo·ka •", "nomina", "Dunia atau alam penuh cinta kasih yang memesona.", "\"Puisi itu menggambarkan keindahan asmaraloka.\""),
        "0006" to DictionaryWord("0006", "arunika", "• a·ru·ni·ka •", "nomina", "Cahaya matahari yang baru terbit di ufuk timur; fajar.", "\"Arunika pagi menyinari dedaunan yang berembun.\""),
        "0007" to DictionaryWord("0007", "atma", "• at·ma •", "nomina", "Jiwa; nyawa; roh kehidupan.", "\"Ketenangan batin menghidupkan kebahagiaan atma.\""),
        "0008" to DictionaryWord("0008", "amerta", "• a·mer·ta •", "adjektiva", "Abadi; tidak dapat mati; air kehidupan.", "\"Karya sastra itu abadi laksana amerta.\""),
        "0009" to DictionaryWord("0009", "agrapana", "• ag·ra·pa·na •", "nomina", "Sumber kehidupan utama; pandangan yang optimis.", "\"Harapan adalah agrapana bagi mereka yang berjuang.\""),
        "0010" to DictionaryWord("0010", "aksara", "• ak·sa·ra •", "nomina", "Sistem simbol grafis yang digunakan manusia untuk berkomunikasi dan menuliskan bahasa.", "\"Aksara Nusantara mencerminkan keragaman budaya bangsa.\""),
        "0011" to DictionaryWord("0011", "alun", "• a·lun •", "nomina", "Gelombang ombak laut yang bergulung-gulung tenang.", "\"Suara alun ombak terdengar menenangkan di malam hari.\""),
        "0012" to DictionaryWord("0012", "anala", "• a·na·la •", "nomina", "Api; semangat yang membakar di dalam jiwa.", "\"Semangat anala berkobar dalam sanubari para pemuda.\""),
        "0020" to DictionaryWord("0020", "bahtera", "• bah·te·ra •", "nomina", "Perahu besar; kapal; lambang kehidupan rumah tangga.", "\"Mereka mengarungi bahtera kehidupan bersama penuh syukur.\""),
        "0050" to DictionaryWord("0050", "baskara", "• bas·ka·ra •", "nomina", "Matahari; surya penerang alam semesta.", "\"Sinar baskara mulai terik di siang hari.\""),
        "0100" to DictionaryWord("0100", "cakrawala", "• cak·ra·wa·la •", "nomina", "Lengkung langit; batas pandangan pemandangan; wawasan.", "\"Membaca buku memperluas cakrawala pemikiran.\""),
        "0200" to DictionaryWord("0200", "cendekia", "• cen·de·kia •", "adjektiva", "Lekas mengerti situasi; cerdas; terpelajar.", "\"Kaum cendekia berperan penting dalam kemajuan bangsa.\""),
        "0300" to DictionaryWord("0300", "derana", "• de·ra·na •", "adjektiva", "Tabah hati; tidak lekas putus asa dalam menghadapi cobaan.", "\"Sikap derana membantunya melewati masa-masa sulit.\""),
        "0500" to DictionaryWord("0500", "harmoni", "• har·mo·ni •", "nomina", "Keselarasan; keserasian bunyi atau relasi antarunsur.", "\"Masyarakat hidup dalam harmoni dan saling menghormati.\""),
        "0777" to DictionaryWord("0777", "gemintang", "• ge·min·tang •", "nomina", "Gugusan bintang-bintang di langit malam.", "\"Langit malam bertabur gemintang yang berkilau.\""),
        "1000" to DictionaryWord("1000", "lentera", "• len·te·ra •", "nomina", "Lampu penerang bertutup kaca; lambang petunjuk dalam kegelapan.", "\"Ilmu adalah lentera penuntun arah kehidupan.\""),
        "1111" to DictionaryWord("1111", "mahakarya", "• ma·ha·kar·ya •", "nomina", "Karya besar yang diciptakan dengan keahlian luar biasa.", "\"Lukisan itu diakui dunia sebagai mahakarya abadi.\""),
        "1234" to DictionaryWord("1234", "kamus", "• ka·mus •", "nomina", "Buku acuan yang memuat kata dan ungkapan beserta maknanya.", "\"Kamus membantu memperkaya perbendaharaan kata.\""),
        "2024" to DictionaryWord("2024", "persada", "• per·sa·da •", "nomina", "Tanah air; tempat yang ditinggikan; gelanggang kehormatan.", "\"Harumkan nama bangsa di persada internasional.\""),
        "2025" to DictionaryWord("2025", "saujana", "• sau·ja·na •", "nomina", "Sejauh mata memandang; hamparan pemandangan luas.", "\"Pemandangan saujana hijau terbentang di lereng bukit.\""),
        "2026" to DictionaryWord("2026", "renjana", "• ren·ja·na •", "nomina", "Rasa hati yang kuat; gairah; rindu yang mendalam.", "\"Ia menuangkan seluruh renjananya ke dalam musik.\""),
        "7777" to DictionaryWord("7777", "swastamita", "• swas·ta·mi·ta •", "nomina", "Pemandangan indah saat matahari terbenam (sunset).", "\"Sore itu langit dihiasi keindahan swastamita.\""),
        "8888" to DictionaryWord("8888", "samudra", "• sa·mud·ra •", "nomina", "Lautan luas tak terhingga; lambang keluasan hati.", "\"Kelapangan hati laksana samudra yang tak bertepi.\""),
        "9999" to DictionaryWord("9999", "nirwana", "• nir·wa·na •", "nomina", "Keadaan atau tempat kedamaian sempurna; surga.", "\"Ketenangan sejati membawa jiwa serasa di nirwana.\"")
    )

    // Extensive realistic dictionary pool for deterministic generation for any other number
    private val vocabularyPool = listOf(
        DictionaryWord("pool", "aksentuasi", "• ak·sen·tu·a·si •", "nomina", "Penitikberatan; penekanan pada bagian tertentu.", "\"Pidato tersebut memberikan aksentuasi pada persatuan.\""),
        DictionaryWord("pool", "anekdot", "• a·nek·dot •", "nomina", "Cerita singkat dan lucu mengenai kejadian nyata.", "\"Penulis menyisipkan anekdot menarik di dalam bukunya.\""),
        DictionaryWord("pool", "artifisial", "• ar·ti·fi·si·al •", "adjektiva", "Buatan; tidak alami; dihasilkan dari karya manusia.", "\"Kecerdasan artifisial berkembang sangat pesat.\""),
        DictionaryWord("pool", "bayang", "• ba·yang •", "nomina", "Gambar yang tampak pada cermin atau pantulan air.", "\"Bayang senja terpantul di permukaan danau.\""),
        DictionaryWord("pool", "bening", "• be·ning •", "adjektiva", "Jernih; bersih; tidak keruh dan tembus pandang.", "\"Air sungai di pegunungan itu sangat bening.\""),
        DictionaryWord("pool", "bias", "• bi·as •", "nomina", "Belokan arah rambat gelombang; simpangan pandangan.", "\"Cahaya matahari mengalami bias saat melewati prisma.\""),
        DictionaryWord("pool", "citra", "• cit·ra •", "nomina", "Rupa; gambaran; kesan mental yang dimiliki seseorang.", "\"Perusahaan menjaga citra positif di mata publik.\""),
        DictionaryWord("pool", "damai", "• da·mai •", "adjektiva", "Tidak ada perang; tenteram; tenang tanpa permusuhan.", "\"Semua insan mendambakan hidup yang rukun dan damai.\""),
        DictionaryWord("pool", "dedikasi", "• de·di·ka·si •", "nomina", "Pengorbanan tenaga, pikiran, dan waktu untuk suatu tujuan.", "\"Dedikasi guru tersebut diapresiasi seluruh masyarakat.\""),
        DictionaryWord("pool", "dialog", "• di·a·log •", "nomina", "Percakapan antara dua orang atau lebih.", "\"Dialog terbuka dapat menyelesaikan berbagai persoalan.\""),
        DictionaryWord("pool", "dinamika", "• di·na·mi·ka •", "nomina", "Gerak kekuatan yang menimbulkan perubahan aktif.", "\"Dinamika kehidupan mengajarkan kita untuk adaptif.\""),
        DictionaryWord("pool", "efisien", "• e·fi·si·en •", "adjektiva", "Tepat guna; berdaya guna; tidak membuang waktu/tenaga.", "\"Penggunaan teknologi membuat kerja lebih efisien.\""),
        DictionaryWord("pool", "eksplorasi", "• eks·plo·ra·si •", "nomina", "Penjelajahan lapangan guna memperoleh pengetahuan baru.", "\"Para peneliti melakukan eksplorasi ke pedalaman hutan.\""),
        DictionaryWord("pool", "elaborasi", "• e·la·bo·ra·si •", "nomina", "Penggarapan secara tekun dan terperinci.", "\"Gagasan tersebut memerlukan elaborasi lebih mendalam.\""),
        DictionaryWord("pool", "empati", "• em·pa·ti •", "nomina", "Keadaan mental memahami perasaan dan emosi pihak lain.", "\"Rasa empati mendorong kita untuk saling tolong-menolong.\""),
        DictionaryWord("pool", "esensi", "• e·sen·si •", "nomina", "Hakikat; inti dasar yang paling utama dari sesuatu.", "\"Esensi pendidikan adalah memanusiakan manusia.\""),
        DictionaryWord("pool", "estetika", "• es·te·ti·ka •", "nomina", "Cabang filsafat yang menelaah keindahan dan seni.", "\"Arsitektur bangunan itu memiliki nilai estetika tinggi.\""),
        DictionaryWord("pool", "falsafah", "• fal·sa·fah •", "nomina", "Pandangan hidup yang menjadi pedoman dan dasar berpikir.", "\"Falsafah Pancasila mempersatukan keberagaman bangsa.\""),
        DictionaryWord("pool", "fajar", "• fa·jar •", "nomina", "Cahaya kemerah-merahan di langit timur menjelang terbit surya.", "\"Suasana fajar terasa sejuk dan damai.\""),
        DictionaryWord("pool", "gairah", "• gai·rah •", "nomina", "Keinginan atau semangat yang kuat untuk mencapai tujuan.", "\"Ia memiliki gairah tinggi dalam mempelajari sains.\""),
        DictionaryWord("pool", "gigih", "• gi·gih •", "adjektiva", "Ulet; teguh pendirian; tidak mudah menyerah.", "\"Perjuangannya yang gigih membuahkan hasil memuaskan.\""),
        DictionaryWord("pool", "harmonis", "• har·mo·nis •", "adjektiva", "Bersangkut paut dengan keselarasan dan keserasian.", "\"Hubungan kerja yang harmonis meningkatkan produktivitas.\""),
        DictionaryWord("pool", "ikhtiar", "• ikh·ti·ar •", "nomina", "Alat atau syarat untuk mencapai maksud; usaha keras.", "\"Kita wajib berusaha dengan ikhtiar yang sungguh-sungguh.\""),
        DictionaryWord("pool", "inovasi", "• i·no·va·si •", "nomina", "Pemasukan atau pengenalan hal-hal yang baru; pembaruan.", "\"Inovasi digital mempermudah aktivitas sehari-hari.\""),
        DictionaryWord("pool", "inspirasi", "• in·spi·ra·si •", "nomina", "Ilham; gagasan kreatif yang timbul dalam pikiran.", "\"Keindahan alam menjadi sumber inspirasi para pelukis.\""),
        DictionaryWord("pool", "integritas", "• in·teg·ri·tas •", "nomina", "Mutu, sifat, atau keadaan yang menunjukkan kesatuan utuh; kejujuran.", "\"Integritas adalah pondasi utama seorang pemimpin.\""),
        DictionaryWord("pool", "intisari", "• in·ti·sa·ri •", "nomina", "Bagian yang terpenting; pokok isi dari suatu wacana.", "\"Buku ini merangkum intisari dari berbagai teori modern.\""),
        DictionaryWord("pool", "intuisi", "• in·tu·i·si •", "nomina", "Daya batin memahami sesuatu tanpa dipikirkan terlebih dahulu.", "\"Intuisi tajam membantunya mengambil keputusan cepat.\""),
        DictionaryWord("pool", "jejak", "• je·jak •", "nomina", "Bekas tapak kaki atau langkah; peninggalan masa lalu.", "\"Jejak sejarah terekam rapi di museum kota.\""),
        DictionaryWord("pool", "jernih", "• jer·nih •", "adjektiva", "Bersih, bening, dan tidak berawan; tenang tanpa keraguan.", "\"Pikiran yang jernih memudahkan penyelesaian masalah.\""),
        DictionaryWord("pool", "kelana", "• ke·la·na •", "verba", "Mengembara; berjalan tanpa tujuan yang tetap.", "\"Ia berkelana menyusuri sudut-sudut nusantara.\""),
        DictionaryWord("pool", "kemilau", "• ke·mi·lau •", "nomina", "Cahaya berkilap-kilap; sinar yang memancar berkilauan.", "\"Kemilau berlian memukau pandangan mata.\""),
        DictionaryWord("pool", "kinasih", "• ki·na·sih •", "adjektiva", "Yang sangat dicintai atau dikasihi sepenuh hati.", "\"Anak kinasih menjadi permata hati keluarga.\""),
        DictionaryWord("pool", "kolaborasi", "• ko·la·bo·ra·si •", "nomina", "Kerja sama antardua pihak atau lebih untuk tujuan bersama.", "\"Kolaborasi riset menghasilkan temuan yang bermanfaat.\""),
        DictionaryWord("pool", "kompas", "• kom·pas •", "nomina", "Alat penunjuk arah mata angin; pedoman penentu haluan.", "\"Kompas memandu pendaki di tengah kabut gunung.\""),
        DictionaryWord("pool", "konstelasi", "• kon·ste·la·si •", "nomina", "Kumpulan bintang berjarak tertentu; susunan atau tata hubungan.", "\"Konstelasi bintang memandu pelaut zaman dahulu.\""),
        DictionaryWord("pool", "kristal", "• kris·tal •", "nomina", "Zat padat dengan susunan atom teratur; kaca bening.", "\"Gelas kristal berkilauan terkena pantulan cahaya lilin.\""),
        DictionaryWord("pool", "langit", "• la·ngit •", "nomina", "Ruang luas tak terhingga yang terbentang di atas bumi.", "\"Langit cerah membentang luas tanpa awan mendung.\""),
        DictionaryWord("pool", "legasi", "• le·ga·si •", "nomina", "Warisan nilai luhur atau karya yang ditinggalkan untuk masa depan.", "\"Kebaikan adalah legasi paling berharga dalam hidup.\""),
        DictionaryWord("pool", "mahir", "• ma·hir •", "adjektiva", "Sangat terlatih dan pandai dalam suatu kecakapan.", "\"Ia sangat mahir memainkan alat musik tradisional.\""),
        DictionaryWord("pool", "makna", "• mak·na •", "nomina", "Arti atau maksud yang terkandung dalam suatu kata atau perbuatan.", "\"Setiap peristiwa menyimpan makna pembelajaran.\""),
        DictionaryWord("pool", "marwah", "• mar·wah •", "nomina", "Kehormatan diri; martabat; harga diri yang dijaga.", "\"Menjaga marwah keluarga adalah kewajiban bersama.\""),
        DictionaryWord("pool", "mentari", "• men·ta·ri •", "nomina", "Matahari; surya sang sumber energi dan cahaya.", "\"Mentari pagi menyapa hangat bumi nusantara.\""),
        DictionaryWord("pool", "morfologi", "• mor·fo·lo·gi •", "nomina", "Cabang linguistik tentang pembentukan kata dan bentuknya.", "\"Kajian morfologi membahas afiksasi kata dalam bahasa.\""),
        DictionaryWord("pool", "naratif", "• na·ra·tif •", "adjektiva", "Bersifat menguraikan atau menceritakan suatu kisah.", "\"Gaya penulisan naratif membuat pembaca terhanyut.\""),
        DictionaryWord("pool", "navigasi", "• na·vi·ga·si •", "nomina", "Ilmu atau cara mengemudikan kapal/pesawat; penunjuk arah.", "\"Sistem navigasi otomatis memudahkan perjalanan.\""),
        DictionaryWord("pool", "nuansa", "• nu·an·sa •", "nomina", "Variasi atau perbedaan halus dalam warna, nada, atau makna.", "\"Lukisan tersebut kaya akan nuansa warna alam.\""),
        DictionaryWord("pool", "orientasi", "• o·ri·en·ta·si •", "nomina", "Peninjauan untuk menentukan sikap atau arah yang tepat.", "\"Program orientasi memperkenalkan budaya kerja baru.\""),
        DictionaryWord("pool", "pancaran", "• pan·ca·ran •", "nomina", "Hasil memancar; semburan sinar cahaya yang hangat.", "\"Pancaran sinar rembulan menerangi pekatnya malam.\""),
        DictionaryWord("pool", "paradigma", "• pa·ra·dig·ma •", "nomina", "Kerangka berpikir; model pola dasar dalam memandang sesuatu.", "\"Perubahan paradigma membuka peluang inovasi baru.\""),
        DictionaryWord("pool", "pelita", "• pe·li·ta •", "nomina", "Lampu berbahan bakar minyak; penuntun di kegelapan.", "\"Kasih sayang orang tua adalah pelita abadi bagi anak.\""),
        DictionaryWord("pool", "pesona", "• pe·so·na •", "nomina", "Daya tarik yang kuat dan memikat hati.", "\"Pesona kepulauan Raja Ampat memikat wisatawan dunia.\""),
        DictionaryWord("pool", "prakarsa", "• pra·kar·sa •", "nomina", "Daya upaya atau tindakan yang pertama kali diambil.", "\"Prakarsa penghijauan lingkungan disambut antusias warga.\""),
        DictionaryWord("pool", "prisma", "• pris·ma •", "nomina", "Benda optik yang membiaskan cahaya menjadi spektrum warna.", "\"Prisma kaca memisahkan berkas cahaya putih menjadi pelangi.\""),
        DictionaryWord("pool", "purwa", "• pur·wa •", "adjektiva", "Mula-mula; zaman dahulu kala; permulaan.", "\"Kisah purwa menceritakan asal-usul peradaban kuno.\""),
        DictionaryWord("pool", "rancangan", "• ran·ca·ngan •", "nomina", "Bagan atau rencana kerja yang tersusun sistematis.", "\"Rancangan tata ruang kota dibuat berkelanjutan.\""),
        DictionaryWord("pool", "refleksi", "• re·flek·si •", "nomina", "Pantulan cermin; perenungan mendalam atas pengalaman hidup.", "\"Momen pergantian tahun cocok untuk melakukan refleksi diri.\""),
        DictionaryWord("pool", "resiliensi", "• re·si·li·en·si •", "nomina", "Kemampuan beradaptasi dan bangkit kembali dari kesulitan.", "\"Resiliensi mental membantu menghadapi berbagai tantangan.\""),
        DictionaryWord("pool", "ritme", "• rit·me •", "nomina", "Irama teratur yang berulang; alunan tempo yang harmonis.", "\"Ritme musik yang syahdu mengiringi ketenangan malam.\""),
        DictionaryWord("pool", "sahaja", "• sa·ha·ja •", "adjektiva", "Sederhana; wajar; tidak berlebih-lebihan.", "\"Gaya hidup bersahaja membawa ketenangan dan kedamaian.\""),
        DictionaryWord("pool", "sintaksis", "• sin·tak·sis •", "nomina", "Cabang ilmu tata bahasa tentang struktur kalimat.", "\"Pemahaman sintaksis membantu menyusun argumen yang logis.\""),
        DictionaryWord("pool", "simfoni", "• sim·fo·ni •", "nomina", "Karya musik orkestra yang kaya akan perpaduan harmoni nada.", "\"Dentingan hujan terdengar laksana simfoni alam.\""),
        DictionaryWord("pool", "sinergi", "• si·ner·gi •", "nomina", "Kegiatan gabungan yang menghasilkan dampak lebih besar.", "\"Sinergi antartim mempercepat pencapaian target.\""),
        DictionaryWord("pool", "sintesis", "• sin·te·sis •", "nomina", "Paduan berbagai unsur menjadi kesatuan yang selaras.", "\"Teori baru ini merupakan sintesis dari riset sebelumnya.\""),
        DictionaryWord("pool", "spektrum", "• spek·trum •", "nomina", "Rentang frekuensi warna atau ragam kemungkinan luas.", "\"Spektrum warna pelangi menghiasi langit setelah hujan.\""),
        DictionaryWord("pool", "spontan", "• spon·tan •", "adjektiva", "Terjadi serta-merta tanpa direncanakan sebelumnya.", "\"Tepuk tangan spontan membahana memenuhi ruangan konser.\""),
        DictionaryWord("pool", "struktur", "• struk·tur •", "nomina", "Cara sesuatu disusun atau dibangun; susunan pola.", "\"Struktur kalimat harus memenuhi kaidah bahasa yang benar.\""),
        DictionaryWord("pool", "sukma", "• suk·ma •", "nomina", "Jiwa; nyawa; roh halus yang memberi kehidupan.", "\"Lantunan doa meresap masuk hingga ke relung sukma.\""),
        DictionaryWord("pool", "talenta", "• ta·len·ta •", "nomina", "Bakat alami pembawaan sejak lahir; keahlian istimewa.", "\"Asah talenta Anda dengan latihan yang disiplin.\""),
        DictionaryWord("pool", "teladan", "• te·la·dan •", "nomina", "Sesuatu yang patut ditiru atau dicontoh; panutan terpuji.", "\"Sikap jujurnya menjadi teladan bagi rekan-rekan kerjanya.\""),
        DictionaryWord("pool", "tempo", "• tem·po •", "nomina", "Kecepatan irama langkah atau lagu; waktu jeda.", "\"Atur tempo berjalan agar tidak cepat lelah saat mendaki.\""),
        DictionaryWord("pool", "teduh", "• te·duh •", "adjektiva", "Terlindung dari panas matahari dan angin kencang; tenang.", "\"Pohon rindang di taman kota memberikan suasana teduh.\""),
        DictionaryWord("pool", "transendensi", "• tran·sen·den·si •", "nomina", "Keadaan melampaui batas pengalaman manusia biasa.", "\"Karya seni itu menghadirkan nilai transendensi spiritual.\""),
        DictionaryWord("pool", "ugahari", "• u·ga·ha·ri •", "adjektiva", "Sedang; pertengahan; tidak berlebihan dalam bersikap.", "\"Pola makan ugahari menjaga kesehatan tubuh tetap prima.\""),
        DictionaryWord("pool", "untung", "• un·tung •", "nomina", "Laba; faedah; nasib baik yang mendatangkan kemudahan.", "\"Kebaikan budi akan mendatangkan untung dan berkah.\""),
        DictionaryWord("pool", "valid", "• va·lid •", "adjektiva", "Sah; berlaku menurut hukum atau bukti yang teruji.", "\"Data yang disajikan terbukti valid dan akurat.\""),
        DictionaryWord("pool", "visi", "• vi·si •", "nomina", "Pandangan jauh ke depan; wawasan cita-cita masa depan.", "\"Visi yang jelas menuntun arah keberhasilan organisasi.\""),
        DictionaryWord("pool", "wacana", "• wa·ca·na •", "nomina", "Komunikasi verbal berupa percakapan atau kajian pemikiran.", "\"Wacana pelestarian lingkungan terus digalakkan.\""),
        DictionaryWord("pool", "wahana", "• wa·ha·na •", "nomina", "Sarana atau alat untuk mencapai tujuan; kendaraan pengangkut.", "\"Pameran ini menjadi wahana berkreasi bagi seniman muda.\""),
        DictionaryWord("pool", "wawasan", "• wa·wa·san •", "nomina", "Hasil pengamatan; tinjauan pandangan; pengetahuan luas.", "\"Pergaulan yang sehat memperluas wawasan kebangsaan.\""),
        DictionaryWord("pool", "wibawa", "• wi·ba·wa •", "nomina", "Karisma; pengaruh dan kehormatan yang disegani banyak orang.", "\"Ketegasan yang adil memancarkan wibawa kepemimpinan.\""),
        DictionaryWord("pool", "zamrud", "• zam·rud •", "nomina", "Batu permata berwarna hijau bening yang sangat indah.", "\"Indonesia dijuluki sebagai Zamrud Khatulistiwa.\"")
    )

    val defaultWord = DictionaryWord(
        code = "0000",
        word = "kosakata",
        syllable = "• ko·sa·ka·ta •",
        partOfSpeech = "nomina",
        definition = "Perbendaharaan kata; seluruh kata yang tersedia dalam suatu bahasa.",
        example = "\"Gunakan keypad angka di bawah untuk mencari nomor indeks entri kata.\""
    )

    /**
     * Finds or deterministically computes a real dictionary word for any typed numeric code.
     */
    fun getWordForCode(code: String): DictionaryWord {
        if (code.isBlank()) return defaultWord

        // 1. Direct curated match
        curatedWords[code]?.let { return it }

        // 2. Deterministic hashing to map any other number into our rich KBBI pool
        val hash = code.hashCode()
        val index = Math.abs(hash) % vocabularyPool.size
        val base = vocabularyPool[index]

        return base.copy(code = code)
    }
}
