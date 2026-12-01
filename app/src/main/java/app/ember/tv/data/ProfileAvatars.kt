package app.ember.tv.data

import app.ember.tv.R

/**
 * Ready-made profile avatars: Microsoft Fluent Emoji 3D heads (MIT, licence in
 * assets/licenses/fluentui-emoji-LICENSE.txt), each drawn on a disc in its own colour.
 * [Avatar.slug] is saved in the profile: never rename or reuse one.
 */
object ProfileAvatars {
    data class Avatar(val slug: String, val name: String, val drawable: Int, val color: Long)

    val all: List<Avatar> = listOf(
        Avatar("fox", "Fox", R.drawable.avatar_fox, 0xFFE8743B),
        Avatar("panda", "Panda", R.drawable.avatar_panda, 0xFF5B6B7A),
        Avatar("koala", "Koala", R.drawable.avatar_koala, 0xFF6F8FA6),
        Avatar("tiger_face", "Tiger", R.drawable.avatar_tiger_face, 0xFFD9822B),
        Avatar("lion", "Lion", R.drawable.avatar_lion, 0xFFC99A2E),
        Avatar("frog", "Frog", R.drawable.avatar_frog, 0xFF4C9A4A),
        Avatar("owl", "Owl", R.drawable.avatar_owl, 0xFF8D6E63),
        Avatar("penguin", "Penguin", R.drawable.avatar_penguin, 0xFF3F5B8A),
        Avatar("unicorn", "Unicorn", R.drawable.avatar_unicorn, 0xFF9C6ADE),
        Avatar("dog_face", "Dog", R.drawable.avatar_dog_face, 0xFFB07A4F),
        Avatar("cat_face", "Cat", R.drawable.avatar_cat_face, 0xFFE0A030),
        Avatar("monkey_face", "Monkey", R.drawable.avatar_monkey_face, 0xFF9A6B4B),
        Avatar("rabbit_face", "Rabbit", R.drawable.avatar_rabbit_face, 0xFFC57BA0),
        Avatar("hamster", "Hamster", R.drawable.avatar_hamster, 0xFFD08A5C),
        Avatar("dragon_face", "Dragon", R.drawable.avatar_dragon_face, 0xFF2E9E83),
        Avatar("octopus", "Octopus", R.drawable.avatar_octopus, 0xFFD2557A),
        Avatar("mouse_face", "Mouse", R.drawable.avatar_mouse_face, 0xFF8A8FA8),
        Avatar("wolf", "Wolf", R.drawable.avatar_wolf, 0xFF607080),
        Avatar("hatching_chick", "Chick", R.drawable.avatar_hatching_chick, 0xFFD9B33A),
        Avatar("pig_face", "Pig", R.drawable.avatar_pig_face, 0xFFD9708A),
        Avatar("bear", "Bear", R.drawable.avatar_bear, 0xFF8B5A3C),
        Avatar("cow_face", "Cow", R.drawable.avatar_cow_face, 0xFF7A8A6A),
        Avatar("horse_face", "Horse", R.drawable.avatar_horse_face, 0xFF8B5E3C),
        Avatar("boar", "Boar", R.drawable.avatar_boar, 0xFF8D5A4A),
        Avatar("polar_bear", "Polar bear", R.drawable.avatar_polar_bear, 0xFF7A9CB8),
        Avatar("raccoon", "Raccoon", R.drawable.avatar_raccoon, 0xFF6B7280),
        Avatar("parrot", "Parrot", R.drawable.avatar_parrot, 0xFFCB4D55),
        Avatar("flamingo", "Flamingo", R.drawable.avatar_flamingo, 0xFFD14780),
        Avatar("turtle", "Turtle", R.drawable.avatar_turtle, 0xFF4C9A6A),
        Avatar("spouting_whale", "Whale", R.drawable.avatar_spouting_whale, 0xFF4791D1),
        Avatar("dolphin", "Dolphin", R.drawable.avatar_dolphin, 0xFF47A0D1),
        Avatar("robot", "Robot", R.drawable.avatar_robot, 0xFF5C7FA3),
        Avatar("alien", "Alien", R.drawable.avatar_alien, 0xFF6CBD5A),
        Avatar("ghost", "Ghost", R.drawable.avatar_ghost, 0xFF8A7FC0),
        Avatar("alien_monster", "Space invader", R.drawable.avatar_alien_monster, 0xFF6D56A1),
        Avatar("t_rex", "T-rex", R.drawable.avatar_t_rex, 0xFF43A87A),
        Avatar("baby_chick", "Baby chick", R.drawable.avatar_baby_chick, 0xFFD19D47),
        Avatar("orangutan", "Orangutan", R.drawable.avatar_orangutan, 0xFFD07045),
        Avatar("peacock", "Peacock", R.drawable.avatar_peacock, 0xFF3E9C8F),
        Avatar("butterfly", "Butterfly", R.drawable.avatar_butterfly, 0xFFAC4A55),
    )

    private val bySlug = all.associateBy { it.slug }
    fun of(slug: String?): Avatar? = slug?.let { bySlug[it] }
}
