package com.example.codeboxtest;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.Base64;
import android.widget.ImageView;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;

/**
 * Project explorer for Codibox Dragon.
 *
 * Stage 19.4:
 * - replaces the "МОИ ФАЙЛЫ" text with the approved Chinese-style dragon
 * - uses compact project header controls and a four-button bottom action bar
 * - retains project browsing, navigation, library and build menu callbacks
 */
public final class ProjectExplorerScreen {

    public interface Listener {
        void onExplorerBack();
        void onExplorerFileSelected(File file);
        void onExplorerOpenLibrary();
    }

    public interface ProjectActionsListener {
        void onCheckProject(File project);
        void onCodeLibrary(File project);
        void onBuildProject(File project);
        void onChooseAndroidJar(File project);
        void onChooseToolchainZip(File project);
    }

    private static final int BG = 0xFFFBF9FF;
    private static final int CARD = 0xFFFFFFFF;
    private static final int PRIMARY = 0xFF680DCC;
    private static final int PRIMARY_LIGHT = 0xFFF0E9FA;
    private static final int TEXT = 0xFF1F2746;
    private static final int MUTED = 0xFF7F7F8C;
    private static final int BLUE = 0xFF7042BF;
    private static final int GREEN = 0xFF7143B6;
    private static final int PINK = 0xFF53358E;

    // The approved purple-and-gold dragon artwork is embedded here to keep this update
    // a SINGLE Java file. No new drawable resource, manifest, or Activity changes.
    private static final String DRAGON_WEBP =
            "UklGRpg/AABXRUJQVlA4WAoAAAAQAAAAkQEAaQAAQUxQSMALAAAB8EZt27It2bYtV8cZFhIWmIBBY7fSzSlldwAGF7cFBmDHfYlddGM390DCpMugy9YTm0a5nH9ssW/7tu" +
            "+H53H9uiNiAvT//v8veJ1af/ovQ7+tmD8MKO51bufRcy6eF0WznEXl4d6Cq4owNXYCdDCmkzSWXwFerRMIYHHxpWzYHMJfHIcMoGaQEsyii7nNMfUCOc/dbrAzDulFg1dC" +
            "SAZFlyNewFp5gvx3NaBrHNKjmJeHkEHxpNtD/a57aCnADQo63uDbSNTcgE4BZFA0WYZ13dEK3cWAa+OQLFCRbD/jhWLJ5cbnByjFv1rggEC7lCeQDa5LolUAtxZJdOHOr0" +
            "9Wyja4ye/wN/Bt7yEHXJdABsWSKB3p9nZpqgOm+k0wFrnKij6aEwG4dPB6BwzwkcFg21IWFn3UNgbucUh/2+7gq/oeSwyw3A7/W/SRno8AXJI+s0Evl2wMlCSgCCT1eNtv" +
            "8fhzj5a94XIHszxUxwEHOg6xQUPpS6AYZP1b3TrlCviYA3aUOiQXrG9tSPfYGKtlwOXFouA3u4AGDu1wAdMqZJ6w02DJ/wEUudTLB2606Wsfc5gkHWo4jy9uaT8vYObt97" +
            "7db+/VCYChknzYzoAiz/lHhSm1SYv8Ulw1ZJ4PcHdxZyJvBPG9Oo6AxR0B6ahsfSYo7uhT6Gf8oTyQ1C4T04o7mgj8S+4PmeB4n0W3HCGpmko/jY+/FA2gdxZ0FoBrCGDb" +
            "jHPwC2SyRnFgN8zNR0UnARxs02vAXw11WGjL7vft6/St8mmgAfR08FksApho0y/AlPNk3Zkt6/NVqgd+xLn8PIc0wcJ/6lrWAKVxqDuw1Sbs22c8vJRcXFplGkjSYQdb1N" +
            "ACswwBnBuHBGywyZarVaQ7EwFf3r+HpKtt0FmSAFpEImCEbVr+UDUy//5qAvPxip9dvCLpaQALdElLgK19DlFlknSxsdEnaU/JGGNsgGlp3Q9YVPfW0W9+lTNjqjh7d7qg" +
            "U4PqttONVBcYNJck4NWUBDDhguNlHkHeVl16/QfPnz4n3lUOLk1pKNbNK8jj5lWUy8nue02lbwFS0gBLPm5Ppt+7t2GvF1crst1HCw1Skr7OizMm3/hOgtW/W24DfnjpIz" +
            "w3RfVaxhiC9WzjnPrhdE1ODH/z8vkJpiTa5Y7X1sGBhe9FQsZkNj+px/eZcRvLOCmcNCUXaH4yice195mEc0NGar2N/enM9SZsZJIqM1dbUgPYLwW1yYUd//4ukfO3LSTM" +
            "QPlX+H//pyz1JPSuUZ0+jOw/L0lA7UTXQHebpHeyF/HzsTUkZJ1MjKr8ehGpr01r33/PnP0T+eggkQCus7WhkEY2l7BfxfcAsR6VwkPkq2NKIk3Hf2OB+muzdAgfHfGeHa" +
            "j+d+SuOhhIKvHTnl5bKJSd/Fpjfh+ONCP7MSJ4rW/tZJvJ79rJpAOmuwqnvMfiDEW6cRF7wwQtyfOXFLTa0PUFBp9ucKCkmvB1mLkpNYjprug2JJgL6+89otq6fEJSgyWJ" +
            "rC0Kyn4eIOvxEOQo0o5of2L90sUFftV2l6TJ5NclEOTRgvJP13fIbH68Ekwm1ligkrCfTxs5pEX3L/x4c9BcG9/Nn7yby6xGbu8tnQ4Dk/WnoMoTGxwxr4bHWOIdGccOAn" +
            "/+4awRf5GkK/zm33XqmzZgttdJ5PfNUgPA4yJ8t3Q44alcGBDRq8gsA/kStVEzNYKOGzdt5ocD99XZMEGPeX324iI8n/K5jTyXmgLdXHrdo4+kPjnwpqTrpk74Jg15YsOP" +
            "uJ/7Guv8yD6qXXF0j6tOPbU/5pwbvBLKfRH5/or6A1M8pCGLt/6yff3Dkg5cSh7KuXvPdwPJs5ttMciTzL4T0xRJOvGMJ3BODtZC0n4VfR7YSO6vw/TyrP8a+djNZtbzuN" +
            "8l340WYHePDtmBeD6SWeNTnFd8F+gEac9BOyikQc5+n9wc7JKMLw5sXlP9jxF892Rfn12BUQDyJcvLo5G1Gc5tBJakqyisuySq/T+zyNNNHvoC5jwrHc2zewzsdqy8R2FX" +
            "XtAgkqNsp7pCtzN0oPYZXEC6SZozzjGC/K0cNvSuEsu1IHPMnUra4GNLD3l3yxaRyLndY16IMXL/s4DcLFWHh2zdfOY/d801d+TB4k7L4PsKSe0cZi2/23caSkjw7yLpEq" +
            "D1qrafJ9nsGuThvfBTy7C6rjYU0NFSOdDKIvW64IKWRx0uZx7QXZdsBPjgsfsu9vDvBPCzEtYK9vXmSAgwi+SDXPWWhlgvdbz0/DOOb7K3rfVGYt82qPk/ZbYangEkATgS" +
            "TswF1kq347ulX5LrAUbIv/sGgr9bGcvbyfoE6ORSRQhZDztW0sEDVhD7LzfXVNLLY5uirsbIED+Tlx118KSdLnN6fccuN2E2lf8PpLh2RSwkU4DzPdRuSqK+lnLp/DXEf7" +
            "4CPxuVO9lDuKdkjuGS9mvU9ur7X1vygwHsWFWJc4cSku5v0UxL1ijZSh+VnL3Ub7DsPcngG0rxkPczdwXOqTrxtsyx6JzufXofK/txhudUJSU3K6sn0N2J8DIHrd/Jrz99" +
            "Mf6s6rJXr7c0C0r55dies0xxXQQvDVi4brikekpjeyTw2MfAjtsNSdNtb9+rpL3XkKfzEyjZk0mSl9Y+6cpWuiy6XiHKyjykJXFh1AWH/4PhZhH2iyDO3japsQLW+Zy8/S" +
            "LBqER0San+oZLUODpSU/O41kgS4Pqr6z4ifM7YYCy/rIZ02JZEYxyrXSHnkMM/+F2ZjBTaSdXrSlI/8iB5VPwkaSZwgA0GWo4g/d3VG348dAc8LGvb/vMTPDLCsdLV6oVE" +
            "P5PLPoQN1QJYs2z04yMXkMWl6fX/PiqQJgK4wCD9J1QNFkrQSOZJk5+Yx1o/X5fe3zvBtRQkar0GieoMJ+NGv43AhJPDHPUVS+LiAsz5lucAhmpWBKPUaONo6Y/j95V5w4" +
            "wBGvKCBgSqcL1yQwJyb1Ag83lHeUfLgYOy1wD31yGsl0TlPMHQImL9VAkbyz4tTLnrnmf9ZuafLgjH1baXwJAaZOz9+XifE0gaHR8VRttoSGJ9avqdBF0t95Vz/CgA0sfB" +
            "+OZUA+AgY3ZE64IkvlAqS9bpw1c6ZQB2/EbEQSYTdpY8T37Ua2IObIlBFcFy/gQFXE7+/xBELUcMDSHvuh5nriG3k+iGgkSIVgWAkUEkpeU+4EtSnDAvZ1SYWgSwHrs13w" +
            "hS/Q2SDgeaezQu383WljQ3bFyZsSOS9KcwDw0lqcDcjP3xj4AlcCw0A+S+BpgxctyL874j5Wcz9HM3JZ9RoKYlKvNQRY61CXAJfHeZpLOBCwSC+l+x0ENEupGMKngevfLb" +
            "pz+mRuck1at7SHk1VeFPAbhdcNo+fCjtK++FcWRVafZeljfbiPQWv9oqKbFc87A65tPhCg/wiwSoxQtKXuJVOe6bPFHaufGZJd6PvaqrRFZyW6nMkQQoeP9pr19XXc7srE" +
            "tSqfQn5sTIyOjv4bs0r/6chp1vFOt1GRkrveF1rLxLA2lAPgyZGRlBJHXNJeXqBMuigc/E9KxM12WKtV4ecOaGyA5SifHXU/7iJ+mh/BmVK1L/YV1kJqiWxq1yV9tXEZ9e" +
            "Sy/nQGXrF+LyTSTVzRtyxvNdn79I7wdTVltMJRc3n3rysA1s+/iL7El7/i6SHFfL7B5I2a2/MjNfesHrk9eTwW5BpMNy4g1V5prUse/u8pwcYF9l/JhbWuxas+PLkX22OE" +
            "HcfaRGR3e4oK/Ct8iDN6SP4Z08S1zyjde9ytEjY/qK7Cr1lazOA0kHc49yuLQslL1OufL21hdCLZECZFjpk4ttVFUcA/w6+579ZVo2P3FHa1lz4xbFeH8eNKkyeNd7shLm" +
            "yntW5n7Zyjt/ULRdMqeqcsb0T8XeJytPG0OqTKpIMjymmcpuu21xvSsZqoKWlam8ZgjpPp8mkjaEk3SxVzNl+/uIJAH0qIpUr15WWpqsVPbTr72xm5zrQsm+xjK8ujL+Ad" +
            "H2kXQycKGqoqWlirZfkEnK12OIVr+7AVZQOCCyMwAA8IwAnQEqkgFqAD4xFIdCoiEMBpbaEAGCWxu3ksAlmKE/2nVhcK7x+YnsT1R+t/2f+7/5n+1/uT8o+1jqfycucv+t" +
            "/gPzX+Z/9p/1X+J9xf52/4f5//QF+nH+t/q395/aT6A/7r9kvcZ/XP87+xv/G+AP80/sX/e/y37//MR/0PUV/k/+B+TPyA/1//O/+n11vYS/df2A/2x///s5f87/5f8D/m" +
            "/Jl/WP9j/9f9r/zPkQ/oP+G/9H5//IB/7fbS/gH/x4kn+o/iB4Df1b8mfNX8Q+Q/vX96/b//Ce31lf6fM133p/e/4rzQ/0n+E8U/yj9Z/139p/HD5CPxr+W/5z+4/kB73n" +
            "uf/A7aTQf776Bfq/9M/2n+H/yv/u/ynpI6kHh72Af59/a//B6vf9XwMPxX+39gH+if6r/2eyb/Qf+b/Rfl/7Wfzr/G/+f/O/AN/L/63/zf8N7aXtK/cX2UP16/9yiO52dX" +
            "RzcesCYT02QcvmOnBQ4r/BSHBWvwQiY1GRKfeay3tvX1M/Lxb+oeefPysS+uFrXHjQme2U1EGH/q7V/hkMR2EECYxyblNhESxrCdzZ7RZWMBc9JjXLnDrzh5SKG2Dprqb6" +
            "+npraNBraC5ixOIJdN8g0IMIv5JyVSJYLrOSWyDjIfY9mkjFPhcoTisBle2ccRWxdSY0gnswF/8qyrYJAu/OGlntOUusZgGvo7ZDjkfCrNlFqxTZN/RjlOvcCDEyrs7YOF" +
            "fb0MsYjghsQe6O1Mt5PePXL2Nt4d+X7UDGhdfyh+b+tlQfwNO+6NvKjQ1+QzcWBplRsbFJVjpJ+jUpwnsLQBVnl33FE336M97A8wpgru0NHBMAVe9Hw8/uSbjZACkyCLOk" +
            "gyg+5N71XLYjYrSoY9lRpUyllxAvvTrMVxqjTeqOF+8T36MT/wfo2yPWvUbTgvacnc68Nt201KWhTNrpWmk+X88l+253aHFFjxunqD8IeZJC9zn+2CInWm8ZOxia4j5aHM" +
            "Uv1kO/bxR1tvZPNNB2WGVMpDdWfduqYgovdi8TBJ4DlvRUwKxkukapx+/UFtiPSU/jcYd4pwMHtFF3ueT/EVkgol53jrqpW7FuWPiwPS8HLavyO5irHw1e3sQnD2q8eytr" +
            "tusX96/ccGP5Bgr79HgD140HvYinbMFnMPf7G+h93TwRG20K9tTewndr5bWEAhfDR6QwLDfOH4dW4n755MTOBRwfFeo9qiPbwU3qwoHyL9xrteBtyvHrRyTpPTbIw65luv" +
            "fv2gNJczq/fH/jp+Cp612A8ZN1PN9jSdzYE2JL0D3eLyjz7yUNUpWr3oho/t+uiZAgCi5z176ars8yYe78TbnH8WdkpnO0AOc97MzIqGQea71gKASjejb14nyv/VtSb77c" +
            "eKzoEiTU8KAaVlZ5jjb5+Q8/7hj0D8iGuuvVkUn6dED8S+mYLQAPm18Lf+s+Jzu/OYRcjZrxYaxNoR8dchHu85DalXxP6z3XwO41EV+rHiJkNc798vXlGB67PgTFDgAA/v" +
            "75UcdRonVAn+5eAAYWX32E6wxvDW9DSg1daUQX1fzw+9EG1/beVuWIx3qYXRCMbVUlEQlfh5+jS/sPCISi4sqPjjk0y7DNbsGzVs2PESJd7iZNYv0NeQdLxO2yx7VoYUEl" +
            "uL7XqTaRA1UrdH+lMVjXbgTsdGdn6/hsqvqOnlytIO0VqDqMwk63GmIyZiyL2wjPNoPpClhDadGXPTFtTyPjyu+v1u2DsHjnI3wKlG9ni9khNzd9rXKoOjWXff+6UrghPW" +
            "C4rYCJ0t8q2mFGnZA1K1ZKI83y6PrGDdAAAAMR3WYrJ9fMDhbQARhCfKz8cyAJN1lTfDq7nvK/MfUMBthlV54eS/zoK4sT1laQWqsaj811P8LPgfIbMUG6Lg2MkdvzSL3L" +
            "MtZaQCC2TBnk1rglQPkA1EkuoYpD3dFGoCSUPPP7m1RdcImVwq/wr0BYU591bDkIephEDmLxUEFMgQ5QTwTIubBNhme8M8kmrpERiVQgKCMDG4MPs9lgx4Gfo14NKZRmJ9" +
            "kxyS0OG2zoSQP6NL3XccxSUxl20Xe2sG7c10Fk9lx7GBMEakOy72CTeHbDOP9gX46YpQQCDmifRQpL4d/5YXYeG8Fqt7wbFHEKeI1YS4K7Wy//kVthdsrfoaSUoCQBRIhu" +
            "mTTVSCD4Oa88zWAMPCId6QFOeT/zJZx/zLaOQaSxkZ5sDb+MQWXpTPEJsjw/Dq8bE3VA2qfgJ8slMRKiCNAN6GCmSAj2lPejSKWnH7ciVW/H+oc6R7pBdL42Dlpq+L2fQR" +
            "kzf5oxI2Rji587wUPF/ViTZO4VAu+EvqUKUMfR9+oYKeW2B4QaqMVQuxHQU/DZtqZl0Yp7032cIeaJxlSVFZqTHbUE7QHie+WWpNW9hB1ZnpEws3i5OK3sOvvtlV+4IBFz" +
            "96ROqNbD60SeG4YpFmrrcrdd9jfTIYcMo92RjegIQjTNjrBabiNGH89KUdvhNARSprYPIEYaA9ISgzp4DwAcv5y5U8ZL9Af+0SjFd682W4zAMhBo0STZp37fYeGrfDZU+w" +
            "w2xMgxWs4GdbVZchdoqCkcKH3YMbTCCcb+MOc6pY0PHUAmXE2Bg9U3SPoADLRsRvkotPHHRk2fNbt7sP1UD3qeHG40/s3r0fG5knj69CtAj5DhRNYazS4yD4Ei5P+4rb5a" +
            "89lUfXXWFHjz99zTcwn872k+NjyEMlO9xHQaZfSi0Id6mLnUA+zupDNCq/E268ZqTInDMmAlTjRnQbf33SMtFo6EM4H7Gp9hF7MrpFAaxdI3JhOfKghzg4CQfUVC7s5Gws" +
            "ghTYWd7KRJWn7iDHrRX/KE+L5fMhRAGsgkPIB8C9Dy6qnGBwYLXGxqAU8Q7L7Jz0hxrFgKRIpi+uvHF2GvwVigESN0xzU9Ai0bCQdQgrzt9S063bFox735HD6j7n/5RSZC" +
            "9hhBI82Ef5EBm3KsUADf+huT4hfGTAl6qfE9c/peSimlwQJtOo/3Hs7PH5WJ+rBzU74W0gn2Q91VbJUX+3PzI+9Qum4CYBSoT3ECeHlqEbRaJ0vQEepRXN7HfJhy+ozKLf" +
            "HddX1Er6Pi8cknuQHMRVh9lhL2LJN/0J+00lfWXJRMBuhsaLt6ypQqCgOc1N8nrdLffSEFOt2Gv8sRS8DcbyCDqQi0MrpCTV3y9JuIZ/L34NkmU7j8/vE4MeGHX/0ip+/w" +
            "z7aJaPyrZ0bKl40VlvGfet1pajbEyoRlyG/RUBzozfa57HBbJyMkydOGWq6xjWSat8/hPH+9kH9ZPLUDq0y2Oj+7hz7FsN9u85Ymz4HWTzyZNK9Sat6mY7AJQiab7PjLDN" +
            "aHk3qwCLKnxh0rrz4zrvRedBNxUa03pN3kRrSjBhxhmjRehUhYT7xg1ENt7oYHhh++4QHEj0RG+4YRWwNSF5+wCP+tQ8AIOipK6cRod1SEUyOqTsgQD1ZIBuM3xvjI8bE+" +
            "RWWXre7Ds+z5uoOsD9T+Yw9R6WB2BU5iT9OWGMq5G1Lg8RiRNizdhhe8g4Ne65eW0qn3y/FFivPq6Lujun2hZFg7Bq1DJ7mFdZlwG1NtUR9FUbJzdKAwCal+M5PYXodHaL" +
            "zwjcIytSV9ZD77McZHTfrwWI0dcMySMk9mOJg3GhVnbR7+b0ijpdPUpMSrfc9gvf/L+CIgln4h1dGvTTm8cd2pv6YOVN17+RXkdXBkqeou4J0QRUwYGsCdHzSToPeHab3B" +
            "YWGbLWo8XjnjupeS56bo2Ff89YrYAkmSZa23IgBONzBW08uBGKyqChblLjn+D2Fbsdl2YJuLzIkcE38KEQAlcsTEzDiouoSubmlTlIW+44DieqW7LKKhpX204Oxp3kCw8/" +
            "85NCQazjLd24zfu4jip83yo8ys1x81BluiCdV8SxB8bgg8m1DMIpq9Jc4/tFBXB2GnJv8c5CqRmnZ7gxyya870RuEKwjz6/5190KLnrqxcQMovSjoZxfOQWORNNUH+anFn" +
            "oo8RZU7QP9vJdroP+Gr95Sybecr4FirJ6AfKP1OL5NUp2RuoR3Xpq1ctUL+is0RCB2n6+FxaovIyVwbI4MxMx9zpyxLpj5YI8lgnrGglifmLARwyVdot9BtbDFbvJydYrQ" +
            "1l1i2yo/jK5mrTxH4Cs11nC8iBKbVFg+DnWOmcXTkEhD1rr7F1NYiMguQu2rlvu8bKSD3diR/98P5YYKLcGvoYQ/TPW7Gc8AxPvHk3GLBU+YL97XxPEO8OsEQzNG3pVfBa" +
            "LAu0G8bZHWin19nUAEye5ew+L+75aHTit5ZihF2fIeRAVkLteTs1BpYZC/NPVZ+jlFv6/cyI0QABDHBGyiDG/4fgtnxab6CMx7ZOAdafxWwHZ08/KquSclqGqIHkeESr5W" +
            "Ajcii5LhjeX7IO+h8Fo8P7dXLRM1OA1RjpeZflIyVMugtAMgfZahM5qiDhBlj9Epd7lSiPRohCj+h0CFOyyxHHJC9UbKKkXvLdLt3XcxxIqMyq00XnEn6+JBCgYurONI0V" +
            "Cb5J89U2X7XOTu/zlE9TvLhROVeHiwnvnzpWBJ4bSG8Ej5ec95IkMzXAO6ChR+wO2UhbZFp5Fdyf7Drj8MNmDr/oUvoggTgTq4FMisSkgFWvjIr8ooVcYbqT9T2pFtNQw2" +
            "TI8um5rxAUtiqJtSjhxMEZ5ugcM5GtHs0hAp1l6jHNl69GHDG7Tn5c38LCphGDDMC79JYq+5kwuBu2U+PznSvoB5rKJvfkgDd7P20E4RxaViYJB8deODpoxonfDWMuE2B6" +
            "p+04dCUT04AB9TUZjc9sfzprLix6GDLnvSHaDDZvte5XtrRDhxehvjfkutc9F4HuGmlVB6+mn+V0YrDiNlsOVM/zBoptYhTAMXD3nFkfaVzcRcNEkEInGto/GLTMP1yPMP" +
            "7wOyjbGD/ojTZC7vpVZQOHKh/0v41zVjVjUK9aGQJWAXMsNoRA0mkh3XO2yDQTkjPdN/tZ52M1I7IRcTRt7oJY1FM6oXbM7gjEonjjKCB9T+SIeBstzbcUB8o0FYDI/hYi" +
            "Qr2O/EmMm4PG3HQEaUqyCNyuWldmwGWnMk/kPqBzV4aHIakH+xn1LMjMAFIPijt++QhMQ0jXXVpPkTfAZQRK6TW6ozwpByRTdvBVnfmT1ZQvX+So8EqNFyra1uZFcDhSPG" +
            "mL96GpO7XblozJa174Sh3Gt18hNtvjHh3PQL/jpWWgg6SvhHPPemhiaR+5jSHXpXZmz1Irj8eVdU2Kzcr9gDOsdTGAjYUKmjTCfPZqxW4i6+XSnf9iXReTq7TZQaja3tF3" +
            "Z+QK1Ok69jeKcBuIIRQxW+zunnwqtzVyJ7sfk82o/QM+v05QUjm8Mk5OSjbfrACz/nAM/hHjnM8btvMsz7j/BxaXsO4st3s+iNbe1gfFVKkN7xUIDqylbCo+8lamaczSBI" +
            "Vh/9/EXoRkoQR9T4A5DUGCSW7jREbMiD59553/QGioRbZg3t4Na0je9EeCaggVrLRP7iKZgBBPpSWz4a/hKnx6SidgaTJb/G5SHTZytUhSqn67OgsFblwdpTwstX/wWPxY" +
            "+c05Q7X0UFMmm2cOa3kgVs7DNCieqWSt+WhRza/FuB7h8wMR3rYbESSnXYIKiCfUBNkMQsGzN7ih8oRfL+ezwJI7QARVQO9oA/kZtGWkC55NGlFgYYQRlbgQWXxD+r+Oh4" +
            "jfiwf0USB81Gi/5dkBV8uFgxF6jMg0q/XqPe/o1U01lfyIHMWZq8o7Tf0oCcS1Y3ROHIInujhuKGCKTygiwdSzz3mGy5FTNfOox21q05Zgh/6mYHZkYBdLg0YB+jvk9jqW" +
            "h0AgDcvu/Qob03u2uWnWbGggUkNiIcpT0zh6Sg1rb/lqN2GnD/XifpCNhb43do2eszBcpJo/Ksk6DbE7b6GBNGtbeGfZbdDoJpweAQvyd3W7wK4jS1jB+fiRcD5cb/imx9" +
            "TocxrBPSxRg6EHRrsTF7IPqxPxshDD2ouDXxfjn1223h616530eRV097gKjNnzmSSkBop/VwXOUEiazRSI5hKN/NRpEO4QFswWJDb5yEcKUGrB93JOtqRra7pQuobLIAKg" +
            "mKfZctHlmmjvEs279RSz4C23qrHbj/wnWNeLCA6WTLpRPLfyyg44N25sGOtH7E6CsF5ZJaHvmgm6fWOci3476SKeSZe0G1asJFMhuKrmgIaK91kzYgGHioncZmaIaC2Sz8" +
            "Pr0kBYpYvIZHPqdvzGHP51g5tQnpnfItsVHf1Qa61OE6Fz3qb+5p9t1wfDYPiiZKE/iEKEsrGustMH0OQhvPtglznaCMQppov6HsLwj8yfIVv/Iga5znwdiZx/V/SqEJuR" +
            "d7G9XxuANC/PauJPAFFjPLrrE+jBkTm3j4E5afaLddFCJ2z4Bilq/FMfZdaTP06kLsHRBnqrNHoKN2gvlqgMvAiCqcg29hN0nLDPFfWo027Tl4PzaBM4Ecn/wxpxl/zRfz" +
            "/VueSm2VHgpFtdZ6oYM/5BNNC1hzrZcW9eP1KfjTnY1jJ0vgGpVg8YAFUn0k9Gp7ZayAwATOoylw23vZQxKh8fvzlyXuhSTT4q/xknmRpqHObYeq8IX7u+9kJBm1g+qMBh" +
            "UQs9ITdC9RxiD9bcSgGyPPOn3wBKPVcul2O/nU2ofPvbjLJnWwIPzO6X3pD7O7EbtoIZrcUwUDbqL8PmIlYmS70rXabZWVcFFp0jWb/+Q4wEGoC8BKNIWE+uV8ikoX4w5F" +
            "OD7WDkF6Lmmoru66dR9GvCuMNp7K48SdaXaKIvLAVrXX4dK+WBqqH6fDX77zv7zeI8L+Tp7ndgliZiX/BZ0CckbGnAQ97jsLOrRZF/YFqj0Vw7tRzKtCQrgATW9T4eOc0U" +
            "6LCl3m1t8mADG2rUNk8tGrYosL+sf4zbObY32qSQ7av/ROFQXNHt9bSkj62wX74vKfNUPgVYAYLGyZUkqH6/bEDoh4bPqpvPNJwHnFD0zCRHHhXhIpAlZ1/HaBwfvK91sK" +
            "fRYotcNKQU6V7NVj5IJMZzstPLbNNBm/gioOcIDkQU++wpzlQ/DEeWKETgGc9HssOj18xbg5qdYuTGSXj/4js992riWSx2Sxj9mqQmKR1nxPCHgndaMhVWeu5u2zg78PbN" +
            "tAQY4UzWsaFrLq1ilbwfo/aY+Uoo+ckWPdk14f8NU/BCO4L/95WwD2FKPnpXrZLvRpHn6QK6xuMQ5zwxbEf/jnSOIC30VWSKEiTFNGygzCrXo4uYluCDNtyxv12KVVouBe" +
            "/Oj/+pULGoKujfy2JonL2opK5DNOqB2K8RUecu9ve0wGRIq2UejxhhoSfdutExJVXRf4FIGk/YqX1tcojHYpbVcReRRtq+OBTeKXeN+2NF26/RQI7kUw1L9c+uL8QUdsKk" +
            "92spBBKYfDNPXNf5jLi5lBJTjPoLN3anBiypUXGA1nrpvy2W9GZaNtmigOgLamrxtnW1wkXbq/HfSEkO6s5Uq9ydOPToCMam9xFbL3ZzZV8PivItfMQpKN8AcfsvbwBwR1" +
            "xwx65mWyjkp9Lh5qRtxxBhyVVLpfWH6bPEvSzymOvcRuqMYmVOwHPQ7PUxzZzP+ZbnH6Up35SGqWdeBo+WgS3jDX+I09kJLPaYygs94AxlqiRPTImDW0k5Ebjq/5ZPemKn" +
            "kyVRXSR87/qbPCUProinA67gQ+Sox01i3+8xCXibptDvOFoMkp6WOXGiMEdKbAuUoumcoLY3Zw3T6J+cceNYNp0RHHMbicWaTWhWC8L2uerFx27mreol7eUO8nttAgMZVp" +
            "xoCvhxqWkwsn7x1Pi6aNBjERRTQBH+jLdq069xGCsLcBhK4BBqBsdlTAQKGfD6lYxILgGzeu0DNlX54GeXDdxzimb8j5Ur3kZ6bqK5a7rOJ6EwHSaOZCD39L8EKOqmtcQK" +
            "htieBOkYfBWhzA1DjxKiPw1JU2ifq3WpxUhFuuA4c7UWb5Dm7J5db2UMlOoPuOqlKDCDhddO5brNJFHTPeBLWsh15niyztzhmYyOJfekbIqPCX04dDaahCLMZNakALcb8D" +
            "eE+umzasm3RNhAgELpRhdpeLMR+i4tVYfvRnu09/OTHi0CxYDZGHu+UJfpWBAhrY2EdN4ohsT3R6BJq+tmKAw/Tf0/7sjKRxw/XMc74uYmvyUbADpyodqPHC/Z8tQItvoc" +
            "7wWWGE3fibPHWNNHd7U7eSTLFTpbobNNYlaVVxGLXfDFGyJ+uH2tZpHnOrsdo0nNUwCz9EThWTPIwx7F5YP9Gx0HDvLIOkOjXoAZ42Iyg0c/8xn9JO7cSVnbeuuH9Ge25r" +
            "dM6wJP/WkRlUtdR/+jPtZcTfx8M7PLc1MTIsI0d0cgtO4fMRhM5KVnRE0s6CBXxPjmYmlCbhhMxyDtvAs6GJ5Aku7q61w7f8oQKLJFGum1MSnyDgjUre123iMOOBRqckGN" +
            "euh5ienb5oeOHhdCeB09dTlaM/shdWO8U8NR0eGiO/mhXvlKNd0deBT4Hg8/S9W3Qbp+2KQfpHRdX3Ba5hXF1aKnQO0wNvH16i7pxyISVYh+/lbG6Wdu1EMO410anI7Hqq" +
            "0d2QjiTWy7eswm2CwEMbYM2Pr1jqL6z5AQnmo2gRHPK/HS+7hV70WQa2nSXbrpwYtqz6b36nlZjh0eWh0W/ywFJZfup+1bhhrNkPW+DdLs5bS0wCAH36TccKru6PbLyqgy" +
            "2RRLxPhNNJk5RREPMXNf54XdstnUI+CWFokgvD8ZG87DoXmbGsP1N7Uz6qMVr1FozHd26UbInKG9/dnXAO52ZaRJ3vrLMhcOpkZSKgtbbsO4HsBzbUoKdjY/3Y5NfIitfu" +
            "NRRmW+kOzudRSIpPLNrSBtfAu0KSr8Lc8WwP1UeR6FYD3UDHJg6wplID+qPSoHvINDcCYqf8lw7sHA+T/ko0Z0UJ2PZS5Q+vunEraNPKL8cTPZp/Q+9jHQOM4aojcpB62R" +
            "ch7G+M7+xzqFzg34Fa/UkUHIIZw6EDr8k7+IyxSYVOac9ILIlth5GviXcHwtKQm9YivtoxJ2ZNY4YCEL7Bt3tTZCfkkbY/Ag/97uZyWCHnD1RcKfQaT0jnkLFcm+R8QA7V" +
            "Kz0TfedgKigrI32YKDCvHhrfOhJqVn+Gv/WaDSNiPu2gB3OozF/PpLiFllLPuvnYmWb6xHgl7VimrUC26Yz/DRMF6BRPgGi7uu847uQK9s5Zbiw9VmYkVbnHALZuo7lrdb" +
            "FL4aPeZFCeZ7QdZ5xar6konk70NJyJyxFK9fL3wvWZldLsVybTj5uE5XlbI7BgUC4Sw3K7LXeQ/9P8b/9dbQ7soQVrBCMtCWFhxKX90bggbyCWFNCF7/jnShvXiERk0N8A" +
            "z9KixAykvArJXJsYeeAbfVDXDwQGAgJSATyfDsT2iOgeOM6A28nmMzdEmLieXdr1P3lKQNeKoj+ZalibbqGglUMUa2tMQU/tiPJyr2/ERFViJWkCVdsRRs5jwpcu+GKSwW" +
            "ZRcg2XsBQGKq9e/MymK5w5MKcaadDoL94Y3WKCS1ZergHmocryFF9C+1vAH1/kxSWW+TTq/BB1WJ2/qz8l7Mtkjjv+1yMBIVr3o5HzQK+eV6rCzTMeHFtRA9CDhhX3gkOF" +
            "HTbfYT5lstCkH6Cwf2LbT9MdxZst72JQ87+awedK0Mc8/QJwKyd2XCYGZ+HxbGSyI/tuh2DtEh0a2qhX/0VmjXTNlMpzlUpREFb8OR3o6NS3AY4KAFJDaJKIc0p4Us77vV" +
            "if+87cadRLnAmf9nRMHAFwKpCtekbOOazE4NZkl+ItU7247NeR7lbOb84YAMeh9bx5u6aLn1crho9sNYqpch8Dlw1Cno18kiJq1AEXO86tCiMM569jQ3GNe/iYNDIQV60S" +
            "ZmLdXORVd5Wy8rfJSiRyi7vYxVTmm45hsWnsKW1uPn/t08rySWhMdEaaJj0pYugPFCM4uS/YeiN1cmQB9rQN1ERxgBfH/J3gegwUC69KSSO5J0zB4bVddegtGrSDFiaPpU" +
            "p448WlUD+eOIYDqvDw8Wo4AyOvVT08BfIf92Mbci3p7XIVV/6fGi1LM5X6Yf3RNbY0kGivsBBra8wtE8Bmo+9rFT/KUIRxnA4v9HNpq0p2scnYJduNDiO96GhzqqhxaXWJ" +
            "hUpwpVQ7r/e8j8K4iav39BTZBsYfRUpDaalCk7Ch+smW3kEdsRotOS+Qe2lQoUgJezlNtsX5aeMZhBz8JXbnXyn3+/iVA6++wMNVXF1gU3jM8w5H1Z7lIeSrNZvpYum7Mt" +
            "VdH/mx/PS9ptnopj9p2XbihVYahgMzTymSaT0cBPHNFbR5yS/5Ou6DiUtvk6sOOh3BocAp9g/tLhK1V+1jgk/Y20ihMnyVSEgzTZ4WwutY5XtEELQzRpSvVR1pJDY3L+bK" +
            "mYiwewtf/wieyf1sNePgTLCPpLgiYqoU+WP17LYH6hD2DGWrAe7GYyUZvXfFxH7+QZjZiQn0+1Je+Jhaf0qEdzFnI+rrB7VvVPTSmUme8/eOAoD90ibtVdM7TzeDBUTYMW" +
            "EskRfDLhM8pcXjIDj6Z5vcgZTFG9hCPa5TNEvLn9db0FjWNz1fEYTj1q+uGrSuElhLt5gFI7erS7xSeaNjPnVN3+1U60YEyh21SBckvTa40H6ksljcTi2CfT6TrCDx15Q5" +
            "oblHCFW8rbUX6YQRoYyww/5XzzEpKJadvPNBHzZzUwVb/OG3aIHo61B/+eaYCoWbnE4fC1ayUJGeUpb0/dBtugeZZn+n6UXVw576469l66YdevOkX19rfiVuXYmnYrsTlD" +
            "czmgFDQQoa0cNnFsnT9CkMwx4rvq+Sf6V1wFxoGwLn2jV7yJMdniGoR0KhtaeBx6ksyoq/OwHJ67BM1d20eLgKcZXgoNMRr7hrivPpBI4twpF4VbcAwITVn4HcuojIUukf" +
            "V4cox6bJfceC2BCkc41a4rN+MYUoaLmZseHEqEwrzlHS/2C+n7/Ap3Hottqs5nUgHy9PpZO8EcY3ABeRTw8ZOSB8nqPVU6E+//8FQroNzEkh4N0UjVrXPfmx1ME+7Dyiih" +
            "JJV24XYT8ELn+zlhQ7qgM2SWDoXm/4oO0HalNap8lBiz3TeHAQaOd8XUGqNcLhayr+gGl93WpMOVZjpAYTlCNt5lqX1u8KFrWnP5Tt9/ApSZPRpSrVnDGqqqU49Scmy2gQ" +
            "u6VF9WKSa/TcMg8QJRQbcDpWylv8okud5YdcppQqeM6dbz1nsm+srC1TdDKQbbOgUQEU73/IuYqhFbU1SVF7DkByIbkl7cFWFf6zOT5nu6dL7OupH53a9Pe7j0jgqaEDgR" +
            "/dBl6jryvTBG1dzpH9X2tIpiAMRSa2XBzNRSJLpP2dZ4pAoyiJ6DE9HHU1XktrcKyW5YLs5MbtateXO4sextqq0knkoLsmZ7zNSqL5nOIq+jHW2gtXYFWbs5c3q00/sGnE" +
            "BD+dpT/2PPLh2p2wITdm2TINSQL7zFfNThyl0TMMRqdbN7zJDTyMXcSYjMqliJ07d2sb7JtKWkvF3vgDlLthjCHnnW0NEF/Oj3euUHvlQcRXdI/J6kBED7hlUYwAKtrWfi" +
            "RHp/FB0rF5FHldLW4k0rYvFWWuZPX1V3+Y2PUwgAHiE4FSESxd7eROOAl1yEGTU4XPM4cSv+kIVWgIY27L36l1tCfJ628MxZGittBvzAS0GLS5dwp71dGu9aMz9dvH0f2S" +
            "/CcHsYbWT8UFtZdCQt2oK3nV8s4volng+QpkMpJImV2urXget77X4Ye27jgfcy5A0BjJ9kp5PHQVPj5eOdP1GQctmiJFPP1fQ48b5C/QMfOCGm6EqRdQjEwy+5kZ+N/2As" +
            "kA3QJ/xDTwlCXUcMVWxJXz/UkGFapuzWaxrIQxqTVNUs6QstfytB9mm5lWFLrH535asgoLgmh6hRuCgJtUESYOSfFQUm+J/jSIjk+dBhR0xK43UVsR3u3Pg7++QQ3e1WMN" +
            "rsXC48KYuPDlF3c5rbIRlHUaxiSC+w+Nz2Gs0uvz5RiULqzOqDCR+NRxQ2us2ff60c8ZqEXVD1pnMyCaELGOORyC6lb8VhfBc6JpFkxK9m1yt7fFJAo8iNEJymoOQiFZAE" +
            "Voo3G7IRiiMyNCfDuNBu20iREMEGFL/lIKyMLJpMXYgJub/oA5F5g62+jloPYno0wNHT3wKybzDHJClja+xcfYzEVMp+uE+sn9dTBswq2AYVcB3TkuvVXHAGCXWfy78l+N" +
            "d8QiFCZDV5KeqrdkrFVUt53feZu6yDW+QKywA/ut0aISDNIrNXuuFszTcGCG4Z5+aMafZQg+lty5k5UZbDFKhRd16rbLH5FeATrZac9+k9A7/6kUSn+JJmgXyhnc6BIhjl" +
            "tcKDMKQK1PV+CC3pzQPFeAzjT0ZYbJHZ48Ikt6RbmeQJVe92caXoJckac08pZJroehMGUTM06DsIGQXdab4Mp6rHYrYAbym3ptFqkUcfYi5GUdGxy/nAhJe175MnYyP1Na" +
            "gRJ4VxLsEVQyx60M6kogsBFiyzHt3gE4Co1RrxFrr5NX+WZhNoX20Ag7pPbHoKo6vCSs3b03Wc6ZVTrY57x5ektVrsbpDZFyovfBKnJpzZGbDCOAjbpEFZ/5YDkx7jIeA4" +
            "Jk5vbKYa6kHajqCA1qKlYjygA7T3NiVwwdoRgOjo22FEAOLzstrrxrmDktr3yH3IDhUOnRoaQSFaq+fPZv88dg089WXyFnhj8Q0IhGJLNNpMoVRLtmomUEsDCeGvcyQozc" +
            "i1VHU/mlaCOokmdbYhP5fA6n7CrUpwK6einwcmO3zYKmrS2bCctFTadL4PErhpgcYiTM93JzVG8/OAbPMC9G+kiIFAIGsUcLRKw/vZnZZBJZaGqnGEG1rWJEBq2yeFPba0" +
            "z1mfBU5k4KSOf/duvVmYEcgQ0ra+NC51Kf/HS7k4193bNT3U7/iQsbdyZvkuHTgvMTJsMxB3G1yxh/Hb+zsRZHKFtIQswKXaQGUfIT4Zzz/DdKJjbGrGVdQYM+R7d59w26" +
            "C9LkBQZHhi0cnZ3R26UjpYbrTEdFLr/O6V7NkcJMUGyf4rtgMKHYRGbqEIH0hOWs9B3Y5v5xSOmMFS3P2+sCi/OMVIXdSYSd8nvxAyYMiRw+pztHrNn/2QESRXW3mCIkOr" +
            "KW57721joiHLxgkX13LWsAvS/LA6+6eukgQrVQuqKWKuiYC3D2p+WsfeXl8T76EDBkCi1jEz5D8Kc8fxFhVM+eyt69o+m6CIkZb36RgoCxfo8cHtCHgUxkKf60HeIRW+kT" +
            "uDNB9dwFyr30hD8XMpYbVawSekGCCgDinMyd9CH5471EzzHYVgdp2NZ+4qnpiukeot7S3F5WE7bLu1wSn7zQUPS66b3BIkC0cApKTXpjED5W5FJriZ52cktIIHtYzklG0J" +
            "+pA6beoSyKybSyGRae0juNTvWIxw3FJSND6wm2Kem4tV8YlgRTeVtumimCGxyrEc9pEagLaIb22MqGCy74+MeAIagtq0CtpqMkvwbbw5jjHXoz+OOxa1pchurqWGMZtgkY" +
            "2s6C7hsMQLJUkScTH7Ue7BruzZ3MQTClWervfjEAmQ0nGANrquTql0aO3XqfZvwd5n1yO7lKf/kD6+NX2liBuF1USQTTfnHN9zKDyWrJPR9JwHkLmLyhC/xOK6dEi7sIvk" +
            "ZLjMWOlIneDAKUzVYVLVABKojZDgciXw23jQ0uttWQpA7XGXW+zSwhGhG+ehJvZFUQYayUKEObCojgOHBpXLimCdIUA/VBZJt32Pn7XJTC4W/XL6ZaFA1JZCWT4Wd4ymmp" +
            "UOLbeVcDt58JB7+L5M6zJM7jCH+Z3+HUkiFHfpMTNyOTnmwF6KqfOQmzowc5nMbG6tjoAEAubZa8vKwi4MbazZFmDi/RZar4qG4GTHyegOlG+fbhgAsFbUYwIF1wHvvdut" +
            "DaBS06e9BjbXEz7QhKvPk4f30mJIPEDEuMDV3jFLflBfQ23WaeBMt55CC1QEzFvNBBZFAZyJqGmoFl8RB87JHp0M3D/s43zH7GuFCH6EDPIS+WvkoVNwSayV4fJYMzpLrB" +
            "zuHTrw7Dibk+8kpIb4g39wPB2yi15GN9+m4WyOmpAd2LjDpCHb8J1CUSvdHpJH5tiU7lwhRcvzB+/JvWc03g6IOFCB/mudhvpQLRXcdg5w664+qc4U/87zEolPK/znE1Mg" +
            "c9qNyObBMrCxxdPior7A6UY4TQduMvem9heUYmaQEQ38GlL5PiMSTwkUH5pFzKYgeln0SfwY62YM0g0ypDy0vFq0kuHxz0b8PAIbglFl8NnK6/fSa2Mt5Gt1Ov54maHAT2" +
            "b5hv8c83NtyDEV3/ntaYxPG/QFJ5nFfKU+RYvVQzX+16LoJdEik6U8bli2sAk8ce2DLpxTl6I+/ONpb1wXvaDCRujUppHb7K7lWmEzkGkz3K/qGKLN/9Zoq9O8NO4mG7b3" +
            "XuuOimfl+QtCVhJ6/ao8eKClgu/NzasKdxNWWYvk+ncgVNOmUq0BcCbpJsiuFCHMaRc21C3qx+wFqPG8N1oNxt3EL2aYmNT5X7/dtaaHI2sBH6bk4DofYaVoXksJO8jjXu" +
            "8ieplGyhGDshcTptsbnCXyToGgfOzbpL+/fZs77rnl0NaoZkMw27oikiDPStI8jABsMbqDuIdkLKoUy1OkZp7bPkUS+8/dxn2XA5gSlfhjqymmZ4FYapXlfywDyhyx69yz" +
            "N42gEZqZdKd92WkEgh0rOSN574orKAWfcOok1RqjBAUNHz3lqUMoMD7QSd2PjuBtxj6hpnW/uRTjZANuP8wv+ZSHNEVW7hiKXG+2UL7hduvMB9txf4q40d7Tpi30yersQA" +
            "1RTqK+j3Vq2lztPVMtQvpYfDj9dxxpsRXkSHOPXj6oPcUVt3jHbQ9Lykb9W8FPt7ef8+BuqkOIU10PaEhtx0LvqsD6+19KEEfsRZkjjxX0bRQk+abvNUsdVHPdF9NSCyPS" +
            "rJwP07wV86kgfXHp132f7dk+bGPLVQfr5v0UwVDxWKs5e5g4ulZt4RXJ8GZBc4BwzooP4AfPfUkdCGr+rS8UfstIen+qAi2NaVhgoEWa6Y7/dFZATCPu532ZIo0RUtIaOP" +
            "NGp3iRGMcqYf1HGJA+gSriz2STDWsYgmv1vLMtEYaDBbWo8+JYp9MFCr0owIA60xJzny2Sh+Qi+VxHhZ4OiFyrzOvRALvvKwuVorRkptB3UBVaBVo9QpEE6MnEJbA4BkxP" +
            "o0wnz+zfy7g9RNjlSCl1BOlP0J871bbBMjNMlY0ITF4D85fe8QaANIyVPFvYr+cE03BsUNFgcQGu3TvAEE4/SnKp+32BndH9FnilVjU/hN2FVoGs7Ad8+AxdXF4Df92uQB" +
            "pTQ1y3DlXxPcoGgs8WlrkhfqctQWFBLvE/mxajxCYlrZAnj4D5YVnY9UHhUm/nMakQcS6dxRPWk2V0HOQhS22kZsoChhG7RBUGxUEB6SBEfSUtzihOQV5/6dB72U5SKfqx" +
            "jKea3kDIbjZsroERIiTWdka4I5bAbw8qRwuN90I3pr2n9p5lNwED8u4QMO0LT7tysjEp5AIOP/n89bXa8dDIBJd67cN1Bma2dnP9tjmCIr5i6i4ZVXjsXBK+OTRqdFrl6m" +
            "QcL90YICYDL7ywOpoI0EbFRQhE9BIWkpeWwYJsErsi2UvhiGWKmKPSmeANuJi/NlxvZvI+AN/nLvBKvA3SmR7neOzosiRWgR0pjmS2aVHI9jeWgSEIt4QjqYzy2f+VTPrx" +
            "mzX6xTU+9fKJOJhOMdFIEwQZNEFwzF+8bHqChznuZHTZzWNbIDGWET7r32xgNp3bBKiKiqplfkfSeVjjLmF8EgLjojWp+FwzYyaM5OululcLbTmjU6TFlAxPaWIBDb25W0" +
            "nVa2Bih6aETBaGoSKbh884bBaSLn0GukdyOBUXxFTcjw2lehOOInY9J067/ZwNXHjdVKexmQn6aWq1N9+uulTc0YRiZf4eehL6o2rtTTkYhwOMUg9MOanmJUIRZONNF+Nh" +
            "RMZ+nvMG6f6qYruoYCZwakyS7uZgfWPsj2cD/2TKaa1gq0vO8V7E0tywiOvwb4LNyXoi/4iojl35Gtx/JqtHtzqSpvhtD6Ln0RCtacpiDTwD0jyRYfC8quSvfr90oLUu/L" +
            "FgMb4AIixZgLHKnJpMhfiCrtCnGkRGWB9YQDDDUMivZY1p6geiyRyiU9aawJ7PHmZ7kn91TxE7U3DM2dD960uO3jZnf6WSiLcE1W7tgrU0huUiJ00wuwddAJGTXOfwWcUk" +
            "0rAAsAAsldbgNDJmtF0RAnRUghGFGMTKB+rvEHdSX+lYg+nDuz5yWfEunOSocfAN0nLK+QlIvnSridzR08TCSg8ex2WsQ1S6t5hynZaeEPmGRXZhDKQL1+hiIeP8aAd9Yd" +
            "UZ+Qrhwe+rE9+AawEepxTsHXnjTAlKtPAk0MUOPyeFlbsHk6cst1P6fMuhIh64RDrFdcu55TQeu2s5Zeqz4ES9ezVBneI03hvoItQrBmEe+T0hbdlzQzTAOppsIzWZjnPo" +
            "Ssuahu79XwUiKCsj1pLMxMne/ORrS5Bo9z1/fXpsWUff+JXTw1AcQw/9ZLgFJ+Js+K5X/oaaigCc2xEMA90A5Yra6sr+skVxoaSCD5mcAJibXAEBTxz+xqxY265T9RelL2" +
            "+R54fS5u2uEx+Gf6ckMo2x+ioAzNhjbrPYAYIy7zIWqR4QONk4zE//AJ+ca/lpo4ZdhrsW992s6L3e4Q85AS8QVUMXHxlB7hjIvKJy8W3kQsxQQnV/nRgv1OHPVrgCFlRF" +
            "0cFFTNpOhlIcK8PT7meTba+hTX3nZMxYbhV+/O5sBto9cn15o70XaFX0JHUmyoYBpUQ79NNRDdUC//3m5Ua9av4YIaUz1Aycb12owvMYV/Vk2kJlIgAa35/DSva0nRpRRy" +
            "0E4WLuE+JdP/nF//45//wwn/+bO6sMINAPNKiCL5Xpuf5EXbUlAeAkhNL1JcWDArf43a+Wu0NRCDhRNXVYGp0Me4z5pbs2nxAp6LWZV7jro0/wh3X5ls1UQ7BJwoBM7wje" +
            "W0Gdq856xwMzTe21qlDgssD+FCjDh8pQnO/ryXrCzZcPZaMR8ts7BbN7TanPy42jFS0aJSocV87/Xh35Kr7pYqhxDos4QxBoFoFRdBt9uZWjy7Pqtr8VklgR+hGlso+Uof" +
            "BxxSrbNyNYz6M9uekMYyBDlZG3T2FxTmZYCUhQgngnkgnzeA4CZk6rhfq3xUMtyP3+ywZruuJJfOYWNDsYZV9dZNDxd+OtczIQevFl3ExPQeosoqlgntjG9/QDG8ccx7FZ" +
            "R9cCtePt8DPQkpk6frHMRcKzC+x38hU5onuQ3KoaKRMhkjCtj0OPT3PbXqX1vyujdc38FdQC5OxCwItQUDiXc/vW0vCWR//nvmDAzgzUi1ELim8scVjPxbCYElTw0DXpYi" +
            "+IQV6g6S1d/HNCMrgwKhNySvScnU0gWzAwyuQSoQZw5tErgGtHnudIk4joykSv0Ejnzv4oF3njkUSqxPKijFTbZlFl2Qz3lPouufjUFrHG3ttdzCN1w0ICZICrGQ5Tlv5w" +
            "Wa2TegS4Okz8j1AuXuEgB/tj6b/b75DhPf/89gz/+lX6QckVJDFZalZu7BlimP/8VPhlTvFN1qRYMqab0h4rlODTIuGzQIk0wW9w6JA7AGFMAf++q/EBz8FNZffrKnCEkB" +
            "8AAAAAAA==";


    private final Activity activity;
    private final File projectRoot;
    private final Listener listener;
    private ProjectActionsListener actionsListener;

    private final FrameLayout rootView;
    private final TextView subtitleView;
    private final TextView pathView;
    private final LinearLayout listContainer;

    private File currentDir;

    public ProjectExplorerScreen(Activity activity, File projectRoot, Listener listener) throws IOException {
        if (activity == null || projectRoot == null || listener == null) {
            throw new IllegalArgumentException("Activity, projectRoot и listener обязательны");
        }
        this.activity = activity;
        this.projectRoot = projectRoot.getCanonicalFile();
        this.listener = listener;
        // MainActivity binds extra actions after the constructor.
        if (listener instanceof ProjectActionsListener) {
            this.actionsListener = (ProjectActionsListener) listener;
        }
        this.currentDir = this.projectRoot;

        rootView = new FrameLayout(activity);
        rootView.setBackgroundColor(BG);

        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        rootView.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        // Compact single-line header, even when Android uses a large font scale.
        header.setPadding(dp(5),dp(6),dp(5),dp(6));
        page.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView back = squareButton("❮", PRIMARY, PRIMARY_LIGHT);
        back.setTextSize(23);
        back.setContentDescription("Назад");
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!goUp()) listener.onExplorerBack();
            }
        });
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(50)));

        LinearLayout titles = new LinearLayout(activity);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titlesParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titlesParams.leftMargin = dp(5);
        titlesParams.rightMargin = dp(10);
        header.addView(titles, titlesParams);

        TextView title = label(projectRoot.getName(), 21, TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setAutoSizeTextTypeUniformWithConfiguration(
                13, 21, 1, TypedValue.COMPLEX_UNIT_SP);
        titles.addView(title);

        subtitleView = label("Файлы проекта", 13, MUTED, false);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleParams.topMargin = dp(4);
        titles.addView(subtitleView, subtitleParams);

        pathView = label("", 11, PRIMARY, true);
        pathView.setSingleLine(true);
        pathView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams pathParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        pathParams.topMargin = dp(6);
        titles.addView(pathView, pathParams);

        TextView menu = squareButton("⋮", PRIMARY, PRIMARY_LIGHT);
        menu.setTextSize(23);
        menu.setContentDescription("Меню проекта");
        menu.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showActionsMenu(v); }
        });
        if(activity instanceof MainActivity){
            DragonStudio studio=((MainActivity)activity).studio;
            header.addView(studio.runButton(projectRoot,null,DragonStudio.V),dp(99),dp(40));
        }
        header.addView(menu, new LinearLayout.LayoutParams(dp(44), dp(50)));

        LinearLayout divider = new LinearLayout(activity);
        if(activity instanceof MainActivity){
            DragonStudio studio=((MainActivity)activity).studio;
            divider.setBackground(new android.graphics.drawable.BitmapDrawable(activity.getResources(),studio.art(true,510,0,806,150)));
            divider.setMinimumHeight(dp(60));
            divider.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        }
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dividerParams.setMargins(dp(18), dp(9), dp(18), dp(12));
        page.addView(divider, dividerParams);

        ScrollView scrollView = new ScrollView(activity);
        scrollView.setFillViewport(true);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        page.addView(scrollView, scrollParams);

        listContainer = new LinearLayout(activity);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(dp(18), 0, dp(18), dp(18));
        scrollView.addView(listContainer, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // Four equal-width controls: never require horizontal scrolling.
        LinearLayout bottomRow = new LinearLayout(activity);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomRow.setGravity(Gravity.CENTER_VERTICAL);
        bottomRow.setPadding(dp(12), dp(8), dp(12), dp(16));
        page.addView(bottomRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView up = bottomAction("↑", BLUE);
        up.setTextSize(34);
        up.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
        up.setContentDescription("Вверх");
        up.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!goUp()) listener.onExplorerBack();
            }
        });
        bottomRow.addView(up, actionParams(0));

        View createFile = fileIconButton();
        createFile.setContentDescription("Создать файл");
        createFile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askCreateFile(); }
        });
        bottomRow.addView(createFile, actionParams(12));

        TextView createFolder = bottomAction("Папка", GREEN);
        createFolder.setTextSize(15);
        createFolder.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
        createFolder.setContentDescription("Создать папку");
        createFolder.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askCreateFolder(); }
        });
        bottomRow.addView(createFolder, actionParams(12));

        TextView palette = bottomAction("🎨", PINK);
        palette.setTextSize(31);
        palette.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
        palette.setContentDescription("Графический редактор");
        palette.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Toast.makeText(activity,
                        "Графический редактор подключим следующим этапом",
                        Toast.LENGTH_SHORT).show();
            }
        });
        bottomRow.addView(palette, actionParams(12));

        refresh();
    }

    public View getView() {
        return rootView;
    }

    /** Required by MainActivity: attaches menu actions to this explorer. */
    public void setProjectActionsListener(ProjectActionsListener listener) {
        this.actionsListener = listener;
    }

    public String getRelativePath() {
        try {
            String root = projectRoot.getCanonicalPath();
            String current = currentDir.getCanonicalPath();
            if (root.equals(current)) return "";
            String prefix = root + File.separator;
            if (!current.startsWith(prefix)) return "";
            return current.substring(prefix.length());
        } catch (IOException e) {
            return "";
        }
    }

    public void restoreRelativePath(String path) {
        if (path == null || path.trim().length() == 0) {
            currentDir = projectRoot;
            refresh();
            return;
        }
        try {
            File candidate = new File(projectRoot, path).getCanonicalFile();
            if (candidate.isDirectory() && isInsideProject(candidate)) {
                currentDir = candidate;
            } else {
                currentDir = projectRoot;
            }
        } catch (IOException e) {
            currentDir = projectRoot;
        }
        refresh();
    }

    private void refresh() {
        listContainer.removeAllViews();
        updatePathCaption();

        File[] children = safeList(currentDir);
        if (children.length == 0) {
            TextView empty = label("Папка пуста. Создайте файл или папку.", 15, MUTED, false);
            empty.setPadding(dp(8), dp(8), dp(8), dp(8));
            listContainer.addView(empty);
            return;
        }
        for (File file : children) {
            listContainer.addView(createEntry(file));
        }
    }

    private void updatePathCaption() {
        String rel = getRelativePath();
        if (rel.length() == 0) {
            pathView.setText("Корень проекта");
        } else {
            pathView.setText(rel.replace(File.separatorChar, '/'));
        }
    }

    private View createEntry(final File file) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(rounded(CARD, 22, 0x14000000, 1));
        card.setElevation(dp(2));

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(10);
        card.setLayoutParams(params);

        TextView icon = label(file.isDirectory() ? "📁" : iconForFile(file.getName()), 24,
                file.isDirectory() ? 0xFFE09A00 : PRIMARY, false);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(36), dp(36));
        card.addView(icon, iconParams);

        LinearLayout middle = new LinearLayout(activity);
        middle.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams middleParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        middleParams.leftMargin = dp(12);
        card.addView(middle, middleParams);

        TextView name = label(file.getName(), 18, TEXT, true);
        middle.addView(name);

        TextView sub = label(file.isDirectory()
                ? describeDirectory(file)
                : describeFile(file), 13, MUTED, false);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        subParams.topMargin = dp(4);
        middle.addView(sub, subParams);

        TextView arrow = label(file.isDirectory() ? "❯" : "✎", 22, PRIMARY, true);
        arrow.setGravity(Gravity.CENTER);
        card.addView(arrow, new LinearLayout.LayoutParams(dp(34), dp(34)));

        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (file.isDirectory()) {
                    currentDir = file;
                    refresh();
                } else {
                    listener.onExplorerFileSelected(file);
                }
            }
        });
        return card;
    }

    private String describeDirectory(File dir) {
        File[] files = safeList(dir);
        return files.length + " элементов";
    }

    private String describeFile(File file) {
        long size = file.length();
        String unit = " Б";
        double value = size;
        if (value >= 1024) {
            value /= 1024d;
            unit = " КБ";
        }
        if (value >= 1024) {
            value /= 1024d;
            unit = " МБ";
        }
        String text = unit.equals(" Б") ? String.valueOf((long) value)
                : String.format(java.util.Locale.US, "%.1f", value);
        return extensionLabel(file.getName()) + " · " + text + unit;
    }

    private String extensionLabel(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot >= name.length() - 1) return "Файл";
        return name.substring(dot + 1).toUpperCase();
    }

    private File[] safeList(File dir) {
        try {
            if (!isInsideProject(dir) || !dir.isDirectory()) return new File[0];
            File[] files = dir.listFiles();
            if (files == null) return new File[0];
            ArrayList<File> visible = new ArrayList<File>();
            for (File file : files) {
                if (!isInsideProject(file)) continue;
                String name = file.getName();
                if (name.startsWith(".")) continue;
                visible.add(file);
            }
            File[] result = visible.toArray(new File[visible.size()]);
            Arrays.sort(result, new Comparator<File>() {
                @Override public int compare(File a, File b) {
                    if (a.isDirectory() && !b.isDirectory()) return -1;
                    if (!a.isDirectory() && b.isDirectory()) return 1;
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            return result;
        } catch (IOException e) {
            return new File[0];
        }
    }

    private boolean isInsideProject(File file) throws IOException {
        String root = projectRoot.getCanonicalPath();
        String path = file.getCanonicalPath();
        return path.equals(root) || path.startsWith(root + File.separator);
    }

    /**
     * Goes to the parent folder. Returns false only at project root, so
     * MainActivity can return to "Мои проекты" when Back is pressed there.
     */
    public boolean goUp() {
        try {
            File canonicalRoot = projectRoot.getCanonicalFile();
            File current = currentDir.getCanonicalFile();
            if (canonicalRoot.equals(current)) return false;
            File parent = current.getParentFile();
            if (parent != null && isInsideProject(parent) && parent.isDirectory()) {
                currentDir = parent;
                refresh();
                return true;
            }
            currentDir = projectRoot;
            refresh();
            return true;
        } catch (IOException e) {
            Toast.makeText(activity, e.getMessage(), Toast.LENGTH_SHORT).show();
            return true;
        }
    }

    private void askCreateFolder() {
        askForName("Новая папка", "Введите имя папки", new NameAction() {
            @Override public void onName(String name) throws IOException {
                ensureSafeSimpleName(name);
                File dir = new File(currentDir, name).getCanonicalFile();
                if (!isInsideProject(dir)) throw new IOException("Путь вне проекта");
                if (dir.exists()) throw new IOException("Папка уже существует");
                if (!dir.mkdir()) throw new IOException("Не удалось создать папку");
                refresh();
            }
        });
    }

    private void askCreateFile() {
        askForName("Новый файл", "Введите имя файла", new NameAction() {
            @Override public void onName(String name) throws IOException {
                ensureSafeSimpleName(name);
                File file = new File(currentDir, name).getCanonicalFile();
                if (!isInsideProject(file)) throw new IOException("Путь вне проекта");
                if (file.exists()) throw new IOException("Файл уже существует");
                writeEmptyFile(file);
                refresh();
            }
        });
    }

    private void askForName(String title, String hint, final NameAction action) {
        final EditText input = new EditText(activity);
        input.setHint(hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(true);
        int pad = dp(12);
        input.setPadding(pad, pad, pad, pad);
        final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(input)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Создать", null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String name = input.getText() == null ? "" : input.getText().toString().trim();
                try {
                    action.onName(name);
                    dialog.dismiss();
                } catch (IOException error) {
                    input.setError(error.getMessage());
                }
            }
        });
    }

    private void ensureSafeSimpleName(String name) throws IOException {
        if (name == null || name.trim().length() == 0) {
            throw new IOException("Введите имя");
        }
        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
            throw new IOException("Используйте только имя без путей");
        }
        if (name.equals(".") || name.equals("..") || name.contains("..")) {
            throw new IOException("Некорректное имя");
        }
        if (name.length() > 80) {
            throw new IOException("Слишком длинное имя");
        }
    }

    private void writeEmptyFile(File file) throws IOException {
        File parent = file.getParentFile();
        if (parent == null || !parent.isDirectory()) {
            throw new IOException("Папка недоступна");
        }
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(new byte[0]);
            output.getFD().sync();
        }
    }

    private void showActionsMenu(View anchor) {
        final int width = Math.min(dp(320),
                activity.getResources().getDisplayMetrics().widthPixels - dp(26));
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(10), dp(10), dp(10), dp(10));
        body.setBackground(rounded(Color.WHITE, 22, 0x1A000000, 1));

        final PopupWindow popup = new PopupWindow(body, width,
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setOutsideTouchable(true);
        popup.setElevation(dp(8));
        popup.setBackgroundDrawable(rounded(Color.WHITE, 22, 0x00000000, 0));

        addPopupAction(body, "✓", "Проверить проект", 0xFF158A40, 0xFFE7F7EB,
                popup, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (actionsListener != null) actionsListener.onCheckProject(projectRoot);
                    }
                });
        addPopupAction(body, "📚", "Библиотека кода", TEXT, 0xFFF6F6FA,
                popup, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (actionsListener != null) actionsListener.onCodeLibrary(projectRoot);
                    }
                });
        addPopupAction(body, "📖", "Библиотека проектов", PRIMARY, 0xFFF1E9FA,
                popup, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        listener.onExplorerOpenLibrary();
                    }
                });
        addPopupAction(body, "⚒", "Сборка APK / AAB", PRIMARY, 0xFFF1E9FA,
                popup, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (actionsListener != null) actionsListener.onBuildProject(projectRoot);
                    }
                });
        addPopupAction(body, "J", "Установить android.jar", TEXT, 0xFFF6F6FA,
                popup, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (actionsListener != null) actionsListener.onChooseAndroidJar(projectRoot);
                    }
                });
        addPopupAction(body, "ZIP", "Установить ZIP инструментов", PRIMARY, 0xFFF1E9FA,
                popup, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (actionsListener != null) actionsListener.onChooseToolchainZip(projectRoot);
                    }
                });

        popup.showAsDropDown(anchor, anchor.getWidth() - width, dp(6));
    }

    private void addPopupAction(LinearLayout parent, String icon, String text, int tint,
                                int fill, final PopupWindow popup,
                                final View.OnClickListener action) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(rounded(fill, 16, 0x00000000, 0));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(6);
        parent.addView(row, params);

        TextView symbol = label(icon, icon.length() >= 3 ? 15 : 22, tint, true);
        symbol.setGravity(Gravity.CENTER);
        row.addView(symbol, new LinearLayout.LayoutParams(dp(44), dp(44)));

        TextView title = label(text, 15, tint, true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.leftMargin = dp(8);
        row.addView(title, titleParams);

        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                popup.dismiss();
                action.onClick(v);
            }
        });
    }

    /** Dragon ribbon: gold diamonds and scalable art between purple lines. */
    private LinearLayout buildFilesDivider() {
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        wrap.setContentDescription("Декоративный дракон — разделитель файлов проекта");

        View left = new View(activity);
        left.setBackgroundColor(PRIMARY);
        wrap.addView(left, new LinearLayout.LayoutParams(0, dp(2), 1f));

        TextView d1 = label("◇", 19, 0xFFD9A219, true);
        d1.setGravity(Gravity.CENTER);
        wrap.addView(d1, new LinearLayout.LayoutParams(dp(25), dp(52)));

        ImageView dragon = new ImageView(activity);
        dragon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        dragon.setAdjustViewBounds(false);
        try {
            byte[] encoded = Base64.decode(DRAGON_WEBP, Base64.DEFAULT);
            Bitmap art = BitmapFactory.decodeByteArray(encoded, 0, encoded.length);
            if (art != null) dragon.setImageBitmap(art);
        } catch (RuntimeException error) {
            // Keep the page usable if an Android build cannot decode the art.
        }
        wrap.addView(dragon, new LinearLayout.LayoutParams(0, dp(56), 4f));

        TextView d2 = label("◇", 19, 0xFFD9A219, true);
        d2.setGravity(Gravity.CENTER);
        wrap.addView(d2, new LinearLayout.LayoutParams(dp(25), dp(52)));

        View right = new View(activity);
        right.setBackgroundColor(PRIMARY);
        wrap.addView(right, new LinearLayout.LayoutParams(0, dp(2), 1f));

        return wrap;
    }

    /** White outline document icon, drawn without extra drawable resources. */
    private View fileIconButton() {
        View result = new View(activity) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                float length = Math.min(getWidth(), getHeight()) * 0.43f;
                float left = (getWidth() - length) / 2f;
                float top = (getHeight() - length) / 2f;
                paint.setColor(Color.WHITE);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(dp(2), length * .075f));
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeCap(Paint.Cap.ROUND);
                Path outline = new Path();
                outline.moveTo(left + length * .16f, top + length * .05f);
                outline.lineTo(left + length * .69f, top + length * .05f);
                outline.lineTo(left + length * .91f, top + length * .28f);
                outline.lineTo(left + length * .91f, top + length * .95f);
                outline.lineTo(left + length * .16f, top + length * .95f);
                outline.close();
                canvas.drawPath(outline, paint);
                Path fold = new Path();
                fold.moveTo(left + length * .68f, top + length * .06f);
                fold.lineTo(left + length * .68f, top + length * .29f);
                fold.lineTo(left + length * .90f, top + length * .29f);
                canvas.drawPath(fold, paint);
                canvas.drawLine(left + length * .30f, top + length * .52f,
                        left + length * .74f, top + length * .52f, paint);
                canvas.drawLine(left + length * .30f, top + length * .70f,
                        left + length * .68f, top + length * .70f, paint);
            }
        };
        result.setBackground(rounded(PRIMARY, 21, 0x00000000, 0));
        return result;
    }

    private TextView squareButton(String text, int textColor, int fill) {
        TextView button = label(text, 24, textColor, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(rounded(fill, 22, 0x00000000, 0));
        return button;
    }

    private TextView bottomAction(String text, int fill) {
        TextView view = label(text, 14, Color.WHITE, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(2), 0, dp(2), 0);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setAutoSizeTextTypeUniformWithConfiguration(
                11, 15, 1, TypedValue.COMPLEX_UNIT_SP);
        view.setBackground(rounded(fill, 21, 0x00000000, 0));
        return view;
    }

    private LinearLayout.LayoutParams actionParams(int leftMarginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, dp(62), 1f);
        if (leftMarginDp > 0) params.leftMargin = dp(6);
        return params;
    }

    private TextView label(String text, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable rounded(int fill, int radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) drawable.setStroke(dp(strokeDp), strokeColor);
        return drawable;
    }

    private String iconForFile(String name) {
        String lower = name == null ? "" : name.toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".java")) return "☕";
        if (lower.endsWith(".xml")) return "◫";
        if (lower.endsWith(".gradle")) return "⚙";
        if (lower.endsWith(".txt")) return "📝";
        if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".webp")) return "🖼";
        if (lower.endsWith(".zip")) return "🗜";
        return "📄";
    }

    private int dp(float value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f);
    }

    private interface NameAction {
        void onName(String name) throws IOException;
    }
}
