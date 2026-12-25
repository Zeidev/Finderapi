package com.finderapi.app.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.ui.graphics.vector.ImageVector
import com.finderapi.app.data.DealDto
import java.util.Locale

enum class DealCategory(
    val id: String,
    val label: String,
    val icon: ImageVector,
    private val keywords: List<String>,
) {
    ALL("all", "Tümü", Icons.Rounded.LocalOffer, emptyList()),
    ELECTRONICS(
        "electronics",
        "Elektronik",
        Icons.Rounded.Devices,
        listOf(
            "telefon", "laptop", "dizüstü", "bilgisayar", "notebook", "tablet", "televizyon",
            " tv", "ekran", "kulaklık", "kulak içi", "hoparlör", "ses sistemi", "mouse", "klavye",
            "monitör", "şarj", "powerbank", "kamera", "fotoğraf makinesi", "drone", "yazıcı",
            "modem", "router", "akıllı saat", "smartwatch", "oyun konsolu", "playstation", "xbox",
            "nintendo", "ssd", "harddisk", "işlemci", "elektronik", "bluetooth",
        ),
    ),
    FASHION(
        "fashion",
        "Moda",
        Icons.Rounded.Checkroom,
        listOf(
            "elbise", "gömlek", "tişört", "pantolon", "kot", "kazak", "hırka", "sweatshirt",
            "mont", "kaban", "ceket", "yelek", "etek", "bluz", "tulum", "takım elbise", "pijama",
            "iç giyim", "çorap", "ayakkabı", "sneaker", " bot", "sandalet", "terlik", "çanta",
            "cüzdan", "kemer", "şapka", "atkı", "bere", "gözlük", "aksesuar", "saat", "kolye",
            "küpe", "bileklik", "moda", "giyim", "şort", "eşofman", "mayo",
        ),
    ),
    BEAUTY(
        "beauty",
        "Kozmetik",
        Icons.Rounded.Spa,
        listOf(
            "parfüm", "kozmetik", "makyaj", "ruj", "maskara", "fondöten", "cilt", "bakım",
            "şampuan", "saç", "krem", "deodorant", "kolonya", "diş macunu", "oje", "epilasyon",
            "tıraş", "güzellik", "maske",
        ),
    ),
    HOME(
        "home",
        "Ev & Yaşam",
        Icons.Rounded.Home,
        listOf(
            "robot süpürge", "süpürge", "kahve", "fritöz", "airfryer", "mutfak", "tencere", "tava",
            "çay", "kettle", "su ısıtıcı", "blender", "mikser", "ütü", "nevresim", "yatak", "yastık",
            "battaniye", "dekorasyon", "mobilya", "koltuk", "masa", "sandalye", "lamba",
            "aydınlatma", "halı", "perde", "banyo", "temizlik", "vazo", "çerçeve", "ev",
        ),
    ),
    SPORT(
        "sport",
        "Spor",
        Icons.Rounded.FitnessCenter,
        listOf(
            "spor", "fitness", "antrenman", "bisiklet", "koşu", "yoga", "pilates", "dambıl",
            "outdoor", "kamp", "matara", "termos", "scooter", "paten", "kamp çadırı",
        ),
    ),
    BABY(
        "baby",
        "Bebek",
        Icons.Rounded.ChildCare,
        listOf("bebek", "çocuk", "oyuncak", "biberon", "puset", "emzik", "lego", "puzzle"),
    ),
    MARKET(
        "market",
        "Market",
        Icons.Rounded.ShoppingCart,
        listOf(
            "gıda", "çikolata", "atıştırmalık", "içecek", "kahvaltı", "baharat", "zeytinyağı",
            "deterjan", "kağıt havlu", "peçete", "kedi", "köpek", "evcil", "mama",
        ),
    ),
    OTHER("other", "Diğer", Icons.Rounded.Category, emptyList());

    companion object {
        val filters: List<DealCategory> = entries.filter { it != OTHER }
    }

    fun matches(haystack: String): Boolean = keywords.any { haystack.contains(it) }
}

fun categorize(text: String): DealCategory {
    val haystack = text.lowercase(Locale("tr", "TR"))
    return DealCategory.filters.firstOrNull { it != DealCategory.ALL && it.matches(haystack) }
        ?: DealCategory.OTHER
}

fun DealDto.categoryGroup(): DealCategory = categorize("$category $name")
