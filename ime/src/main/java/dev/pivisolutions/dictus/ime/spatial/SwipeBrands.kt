// The brand names a swipe reads in each language (#432), iOS `SwipeBrandList.swift`
// (getdictus/dictus-ios develop 48acfa2c, DictusCore/Sources/DictusCore/SpatialDecoder/SwipeBrandList.swift,
// #1090), copied unchanged: iOS generated it against the same `de.hextm`, `en.hextm`, `es.hextm` and
// `fr.hextm` and the same `CuratedNames` as Android's, so its per-language filters hold here.
//
// Source: Wikidata, https://www.wikidata.org, under CC0 1.0
// (https://creativecommons.org/publicdomain/zero/1.0/, https://www.wikidata.org/wiki/Wikidata:Licensing):
// no attribution is required. Query run by iOS on 2026-11-27 (items of the types brand, business,
// public company, enterprise, corporation, website, mobile app, service on internet and online
// service with at least 20 sitelinks, and their English label). Each label lost its corporate
// suffix and was kept only as one word of 3 letters or more, not all lowercase and not an acronym
// of 4 capitals or fewer; the first 100 by sitelinks, plus Samsung and Android. Per language, a name
// is kept only where the language's swipe model lacks the word, its letters are on the keys and
// `CuratedNames` does not already spell it; then iOS's rule v3 dropped a name that takes the first
// reading of a common dictionary word on the swipe bench (de: Nike, Gucci, Flickr, Lego; en: SpaceX,
// Sony, Boeing, Honda, Mazda, Flickr, Tata, Coursera; es: Ford, Audi, Nokia, Pixar, Mac, Fiat, Rolex,
// Android; fr: Ford, Intel, PayPal, Barbie, Reuters, Kia, Android).
package dev.pivisolutions.dictus.ime.spatial

/**
 * Well-known brand names a swipe reads in their casing: « Apple », « Samsung », « GitHub »
 * mid-sentence (iOS `SwipeBrands`, SwipeBrands.swift:17-24).
 *
 * WHY a list per language, not [dev.pivisolutions.dictus.ime.suggestion.CuratedNames]: each name is
 * also a word somewhere (« apple » in English, « google » the verb), so tap typing cannot recase it
 * everywhere. A language reads a name only where its swipe model lacks the word.
 */
internal object SwipeBrands {
    /** The brand names [language]'s swipe reads, in their casing; empty for a language with no list. */
    fun names(language: String): List<String> = byLanguage[language].orEmpty()

    /** Best known first. */
    private val byLanguage = mapOf(
        "de" to listOf(
            "Microsoft", "Toyota", "Nintendo", "Amazon", "SpaceX", "Sony", "Nokia", "Wikinews", "Adidas",
            "Forbes", "Honda", "Wikispecies", "Intel", "OpenAI", "Huawei", "PayPal", "Pixar", "Yamaha",
            "Mac", "eBay", "Myspace", "Turkish", "Xiaomi", "Adobe", "Lamborghini", "Nupedia", "Nvidia",
            "Lenovo", "Suzuki", "Mazda", "GitHub", "Kia", "Billboard", "Panasonic", "Siemens", "United",
            "Gazprom", "Motorola", "Oracle", "Hyundai", "Pfizer", "Shell", "Aeroflot", "Ryanair", "Toshiba",
            "Yandex", "Uber", "American", "Baidu", "ExxonMobil", "Alibaba", "Mitsubishi", "Tata", "Cisco",
            "Volkswagen", "Coursera", "Nikon", "Prada", "TotalEnergies", "WorldCat", "PepsiCo", "Rolex",
            "Singapore", "SoundCloud", "Samsung",
        ),
        "en" to listOf(
            "Microsoft", "Toyota", "Nintendo", "Audi", "Nokia", "Skype", "Wikinews", "Adidas", "Forbes",
            "Wikispecies", "Lufthansa", "OpenAI", "Ferrari", "Huawei", "PayPal", "Pixar", "Yamaha",
            "Porsche", "eBay", "Nissan", "Reuters", "Myspace", "Nike", "Turkish", "Xiaomi", "Lamborghini",
            "Nupedia", "Nvidia", "Lenovo", "Suzuki", "GitHub", "Kia", "Panasonic", "Gazprom", "Motorola",
            "Hyundai", "Pfizer", "Aeroflot", "Gucci", "Ryanair", "Toshiba", "Yandex", "Uber", "American",
            "Baidu", "ExxonMobil", "Lego", "Alibaba", "Mitsubishi", "Volkswagen", "Malaysia", "Nikon",
            "Prada", "TotalEnergies", "WorldCat", "Bayer", "PepsiCo", "Rolex", "Singapore", "SoundCloud",
            "Samsung",
        ),
        "es" to listOf(
            "Google", "Apple", "Microsoft", "Toyota", "Nintendo", "Amazon", "SpaceX", "Sony", "Skype",
            "Wikinews", "Adidas", "Boeing", "Forbes", "Wikispecies", "Intel", "Lufthansa", "OpenAI",
            "Ferrari", "Huawei", "PayPal", "Yamaha", "Barbie", "Nestlé", "Porsche", "eBay", "Nissan",
            "Reuters", "Myspace", "Nike", "Turkish", "Xiaomi", "Lamborghini", "Nupedia", "Nvidia", "Lenovo",
            "Suzuki", "Mazda", "GitHub", "Kia", "Billboard", "Panasonic", "Siemens", "United", "Gazprom",
            "Motorola", "Oracle", "Alphabet", "Hyundai", "Pfizer", "Shell", "Aeroflot", "Gucci", "Ryanair",
            "Toshiba", "Blogger", "Flickr", "Yandex", "Uber", "American", "Baidu", "ExxonMobil", "Alibaba",
            "Mitsubishi", "Volkswagen", "Malaysia", "Coursera", "Jeep", "Nikon", "Prada", "TotalEnergies",
            "Vogue", "WorldCat", "Bayer", "PepsiCo", "Singapore", "SoundCloud", "Samsung",
        ),
        "fr" to listOf(
            "Google", "Apple", "Microsoft", "Toyota", "Nintendo", "Amazon", "SpaceX", "Audi", "Sony",
            "Nokia", "Skype", "Wikinews", "Adidas", "Boeing", "Forbes", "Honda", "Wikispecies", "Lufthansa",
            "Time", "OpenAI", "Ferrari", "Huawei", "Pixar", "Yamaha", "Nestlé", "Porsche", "eBay", "General",
            "Nissan", "Myspace", "Nike", "Turkish", "Xiaomi", "Lamborghini", "Nupedia", "Nvidia", "Lenovo",
            "Suzuki", "Mazda", "GitHub", "Billboard", "Panasonic", "United", "Gazprom", "Motorola",
            "Hyundai", "Pfizer", "Aeroflot", "Gucci", "Ryanair", "Toshiba", "Blogger", "Flickr", "Yandex",
            "Uber", "American", "Baidu", "ExxonMobil", "Lego", "Alibaba", "Mitsubishi", "Cisco",
            "Volkswagen", "Malaysia", "Coursera", "Nikon", "Prada", "TotalEnergies", "WorldCat", "PepsiCo",
            "Rolex", "Singapore", "SoundCloud", "Samsung",
        ),
    )
}
