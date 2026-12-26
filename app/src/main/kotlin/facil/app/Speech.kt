package facil.app

import android.content.Context
import kotlinx.coroutines.MainScope

/** One pair of ears and one mouth for all of Fácil. The screen and the keyboard share them, since each takes a lot of memory. */
class Speech private constructor(app: Context) {
    private val scope = MainScope()
    val pack = Pack(app, scope)
    val ears = Ears(app, pack, scope)
    val mouth = Mouth(app, pack, scope)

    companion object {
        private var one: Speech? = null
        fun of(context: Context) = one ?: Speech(context.applicationContext).also { one = it }
    }
}
