package app.marumaru

import kotlin.test.Test
import kotlin.test.assertEquals

/** NIP-44 v2 official test vectors (github.com/paulmillr/nip44, nip44.vectors.json). */
class Nip44Test {
    private fun hex(b: ByteArray) = NostrSign.hex(b)
    private fun bytes(h: String) = NostrSign.bytes(h)

    @Test fun conversationKeys() {
        assertEquals("3dfef0ce2a4d80a25e7a328accf73448ef67096f65f79588e358d9a0eb9013f1", hex(Nip44.conversationKey(bytes("315e59ff51cb9209768cf7da80791ddcaae56ac9775eb25b6dee1234bc5d2268"), bytes("c2f9d9948dc8c7c38321e4b85c8558872eafa0641cd269db76848a6073e69133"))))
        assertEquals("4d14f36e81b8452128da64fe6f1eae873baae2f444b02c950b90e43553f2178b", hex(Nip44.conversationKey(bytes("a1e37752c9fdc1273be53f68c5f74be7c8905728e8de75800b94262f9497c86e"), bytes("03bb7947065dde12ba991ea045132581d0954f042c84e06d8c00066e23c1a800"))))
        assertEquals("9c00b769d5f54d02bf175b7284a1cbd28b6911b06cda6666b2243561ac96bad7", hex(Nip44.conversationKey(bytes("98a5902fd67518a0c900f0fb62158f278f94a21d6f9d33d30cd3091195500311"), bytes("aae65c15f98e5e677b5050de82e3aba47a6fe49b3dab7863cf35d9478ba9f7d1"))))
        assertEquals("19f934aafd3324e8415299b64df42049afaa051c71c98d0aa10e1081f2e3e2ba", hex(Nip44.conversationKey(bytes("86ae5ac8034eb2542ce23ec2f84375655dab7f836836bbd3c54cefe9fdc9c19f"), bytes("59f90272378089d73f1339710c02e2be6db584e9cdbe86eed3578f0c67c23585"))))
        assertEquals("c833bbb292956c43366145326d53b955ffb5da4e4998a2d853611841903f5442", hex(Nip44.conversationKey(bytes("2528c287fe822421bc0dc4c3615878eb98e8a8c31657616d08b29c00ce209e34"), bytes("f66ea16104c01a1c532e03f166c5370a22a5505753005a566366097150c6df60"))))
        assertEquals("4bf304d3c8c4608864c0fe03890b90279328cd24a018ffa9eb8f8ccec06b505d", hex(Nip44.conversationKey(bytes("49808637b2d21129478041813aceb6f2c9d4929cd1303cdaf4fbdbd690905ff2"), bytes("74d2aab13e97827ea21baf253ad7e39b974bb2498cc747cdb168582a11847b65"))))
        assertEquals("a3a575dd66d45e9379904047ebfb9a7873c471687d0535db00ef2daa24b391db", hex(Nip44.conversationKey(bytes("af67c382106242c5baabf856efdc0629cc1c5b4061f85b8ceaba52aa7e4b4082"), bytes("bdaf0001d63e7ec994fad736eab178ee3c2d7cfc925ae29f37d19224486db57b"))))
        assertEquals("a39970a667b7f861f100e3827f4adbf6f464e2697686fe1a81aeda817d6b8bdf", hex(Nip44.conversationKey(bytes("0e44e2d1db3c1717b05ffa0f08d102a09c554a1cbbf678ab158b259a44e682f1"), bytes("1ffa76c5cc7a836af6914b840483726207cb750889753d7499fb8b76aa8fe0de"))))
        assertEquals("72c21075f4b2349ce01a3e604e02a9ab9f07e35dd07eff746de348b4f3c6365e", hex(Nip44.conversationKey(bytes("5fc0070dbd0666dbddc21d788db04050b86ed8b456b080794c2a0c8e33287bb6"), bytes("31990752f296dd22e146c9e6f152a269d84b241cc95bb3ff8ec341628a54caf0"))))
        assertEquals("dd152a76b44e63d1afd4dfff0785fa07b3e494a9e8401aba31ff925caeb8f5b1", hex(Nip44.conversationKey(bytes("1b7de0d64d9b12ddbb52ef217a3a7c47c4362ce7ea837d760dad58ab313cba64"), bytes("24383541dd8083b93d144b431679d70ef4eec10c98fceef1eff08b1d81d4b065"))))
        assertEquals("770519e803b80f411c34aef59c3ca018608842ebf53909c48d35250bd9323af6", hex(Nip44.conversationKey(bytes("df2f560e213ca5fb33b9ecde771c7c0cbd30f1cf43c2c24de54480069d9ab0af"), bytes("eeea26e552fc8b5e377acaa03e47daa2d7b0c787fac1e0774c9504d9094c430e"))))
        assertEquals("46a14ee7e80e439ec75c66f04ad824b53a632b8409a29bbb7c192e43c00bb795", hex(Nip44.conversationKey(bytes("cffff919fcc07b8003fdc63bc8a00c0f5dc81022c1c927c62c597352190d95b9"), bytes("eb5c3cca1a968e26684e5b0eb733aecfc844f95a09ac4e126a9e58a4e4902f92"))))
    }

    @Test fun paddedLengths() {
        assertEquals(32, Nip44.paddedLength(16))
        assertEquals(32, Nip44.paddedLength(32))
        assertEquals(64, Nip44.paddedLength(33))
        assertEquals(64, Nip44.paddedLength(37))
        assertEquals(64, Nip44.paddedLength(45))
        assertEquals(64, Nip44.paddedLength(49))
        assertEquals(64, Nip44.paddedLength(64))
        assertEquals(96, Nip44.paddedLength(65))
        assertEquals(128, Nip44.paddedLength(100))
        assertEquals(128, Nip44.paddedLength(111))
        assertEquals(224, Nip44.paddedLength(200))
        assertEquals(256, Nip44.paddedLength(250))
        assertEquals(320, Nip44.paddedLength(320))
        assertEquals(384, Nip44.paddedLength(383))
        assertEquals(384, Nip44.paddedLength(384))
        assertEquals(448, Nip44.paddedLength(400))
        assertEquals(512, Nip44.paddedLength(500))
        assertEquals(512, Nip44.paddedLength(512))
        assertEquals(640, Nip44.paddedLength(515))
        assertEquals(768, Nip44.paddedLength(700))
        assertEquals(896, Nip44.paddedLength(800))
        assertEquals(1024, Nip44.paddedLength(900))
        assertEquals(1024, Nip44.paddedLength(1020))
        assertEquals(65536, Nip44.paddedLength(65536))
    }

    @Test fun messageKeys() {
        val ck = bytes("a1a3d60f3470a8612633924e91febf96dc5366ce130f658b1f0fc652c20b3b54")
        Nip44.messageKeys(ck, bytes("e1e6f880560d6d149ed83dcc7e5861ee62a5ee051f7fde9975fe5d25d2a02d72")).let { (c, n, h) -> assertEquals("f145f3bed47cb70dbeaac07f3a3fe683e822b3715edb7c4fe310829014ce7d76", hex(c)); assertEquals("c4ad129bb01180c0933a160c", hex(n)); assertEquals("027c1db445f05e2eee864a0975b0ddef5b7110583c8c192de3732571ca5838c4", hex(h)) }
        Nip44.messageKeys(ck, bytes("e1d6d28c46de60168b43d79dacc519698512ec35e8ccb12640fc8e9f26121101")).let { (c, n, h) -> assertEquals("e35b88f8d4a8f1606c5082f7a64b100e5d85fcdb2e62aeafbec03fb9e860ad92", hex(c)); assertEquals("22925e920cee4a50a478be90", hex(n)); assertEquals("46a7c55d4283cb0df1d5e29540be67abfe709e3b2e14b7bf9976e6df994ded30", hex(h)) }
        Nip44.messageKeys(ck, bytes("cfc13bef512ac9c15951ab00030dfaf2626fdca638dedb35f2993a9eeb85d650")).let { (c, n, h) -> assertEquals("020783eb35fdf5b80ef8c75377f4e937efb26bcbad0e61b4190e39939860c4bf", hex(c)); assertEquals("d3594987af769a52904656ac", hex(n)); assertEquals("237ec0ccb6ebd53d179fa8fd319e092acff599ef174c1fdafd499ef2b8dee745", hex(h)) }
        Nip44.messageKeys(ck, bytes("ea6eb84cac23c5c1607c334e8bdf66f7977a7e374052327ec28c6906cbe25967")).let { (c, n, h) -> assertEquals("ff68db24b34fa62c78ac5ffeeaf19533afaedf651fb6a08384e46787f6ce94be", hex(c)); assertEquals("50bb859aa2dde938cc49ec7a", hex(n)); assertEquals("06ff32e1f7b29753a727d7927b25c2dd175aca47751462d37a2039023ec6b5a6", hex(h)) }
        Nip44.messageKeys(ck, bytes("8c2e1dd3792802f1f9f7842e0323e5d52ad7472daf360f26e15f97290173605d")).let { (c, n, h) -> assertEquals("2f9daeda8683fdeede81adac247c63cc7671fa817a1fd47352e95d9487989d8b", hex(c)); assertEquals("400224ba67fc2f1b76736916", hex(n)); assertEquals("465c05302aeeb514e41c13ed6405297e261048cfb75a6f851ffa5b445b746e4b", hex(h)) }
    }

    @Test fun encryptAndDecrypt() {
        run {
            val ck = Nip44.conversationKey(bytes("0000000000000000000000000000000000000000000000000000000000000001"), bytes(NostrSign.pubkey("0000000000000000000000000000000000000000000000000000000000000002")))
            assertEquals("c41c775356fd92eadc63ff5a0dc1da211b268cbea22316767095b2871ea1412d", hex(ck))
            assertEquals("AgAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAABee0G5VSK0/9YypIObAtDKfYEAjD35uVkHyB0F4DwrcNaCXlCWZKaArsGrY6M9wnuTMxWfp1RTN9Xga8no+kF5Vsb", Nip44.encrypt("a", ck, bytes("0000000000000000000000000000000000000000000000000000000000000001")))
            assertEquals("a", Nip44.decrypt("AgAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAABee0G5VSK0/9YypIObAtDKfYEAjD35uVkHyB0F4DwrcNaCXlCWZKaArsGrY6M9wnuTMxWfp1RTN9Xga8no+kF5Vsb", ck))
        }
        run {
            val ck = Nip44.conversationKey(bytes("0000000000000000000000000000000000000000000000000000000000000002"), bytes(NostrSign.pubkey("0000000000000000000000000000000000000000000000000000000000000001")))
            assertEquals("c41c775356fd92eadc63ff5a0dc1da211b268cbea22316767095b2871ea1412d", hex(ck))
            assertEquals("AvAAAAAAAAAAAAAAAAAAAPAAAAAAAAAAAAAAAAAAAAAPSKSK6is9ngkX2+cSq85Th16oRTISAOfhStnixqZziKMDvB0QQzgFZdjLTPicCJaV8nDITO+QfaQ61+KbWQIOO2Yj", Nip44.encrypt("\ud83c\udf55\ud83e\udec3", ck, bytes("f00000000000000000000000000000f00000000000000000000000000000000f")))
            assertEquals("\ud83c\udf55\ud83e\udec3", Nip44.decrypt("AvAAAAAAAAAAAAAAAAAAAPAAAAAAAAAAAAAAAAAAAAAPSKSK6is9ngkX2+cSq85Th16oRTISAOfhStnixqZziKMDvB0QQzgFZdjLTPicCJaV8nDITO+QfaQ61+KbWQIOO2Yj", ck))
        }
        run {
            val ck = Nip44.conversationKey(bytes("5c0c523f52a5b6fad39ed2403092df8cebc36318b39383bca6c00808626fab3a"), bytes(NostrSign.pubkey("4b22aa260e4acb7021e32f38a6cdf4b673c6a277755bfce287e370c924dc936d")))
            assertEquals("3e2b52a63be47d34fe0a80e34e73d436d6963bc8f39827f327057a9986c20a45", hex(ck))
            assertEquals("ArY1I2xC2yDwIbuNHN/1ynXdGgzHLqdCrXUPMwELJPc7s7JqlCMJBAIIjfkpHReBPXeoMCyuClwgbT419jUWU1PwaNl4FEQYKCDKVJz+97Mp3K+Q2YGa77B6gpxB/lr1QgoqpDf7wDVrDmOqGoiPjWDqy8KzLueKDcm9BVP8xeTJIxs=", Nip44.encrypt("\u8868\u30dd\u3042A\u9dd7\u0152\u00e9\uff22\u900d\u00dc\u00df\u00aa\u0105\u00f1\u4e02\u3400\ud840\udc00", ck, bytes("b635236c42db20f021bb8d1cdff5ca75dd1a0cc72ea742ad750f33010b24f73b")))
            assertEquals("\u8868\u30dd\u3042A\u9dd7\u0152\u00e9\uff22\u900d\u00dc\u00df\u00aa\u0105\u00f1\u4e02\u3400\ud840\udc00", Nip44.decrypt("ArY1I2xC2yDwIbuNHN/1ynXdGgzHLqdCrXUPMwELJPc7s7JqlCMJBAIIjfkpHReBPXeoMCyuClwgbT419jUWU1PwaNl4FEQYKCDKVJz+97Mp3K+Q2YGa77B6gpxB/lr1QgoqpDf7wDVrDmOqGoiPjWDqy8KzLueKDcm9BVP8xeTJIxs=", ck))
        }
        run {
            val ck = Nip44.conversationKey(bytes("8f40e50a84a7462e2b8d24c28898ef1f23359fff50d8c509e6fb7ce06e142f9c"), bytes(NostrSign.pubkey("b9b0a1e9cc20100c5faa3bbe2777303d25950616c4c6a3fa2e3e046f936ec2ba")))
            assertEquals("d5a2f879123145a4b291d767428870f5a8d9e5007193321795b40183d4ab8c2b", hex(ck))
            assertEquals("ArIJia3D3cQc0sQ1lSwNWakTFdjFIY1QQFc/w3SVQ6yvbG2S0x4Yu86QGwPTy7mP3961I1XqB6SFFTzqDZZavhxoWMj7mEVGMQIsh2RLWI5EYQaQDIePSnXPlzf7CIt+voTD", Nip44.encrypt("ability\ud83e\udd1d\u7684 \u023a\u023e", ck, bytes("b20989adc3ddc41cd2c435952c0d59a91315d8c5218d5040573fc3749543acaf")))
            assertEquals("ability\ud83e\udd1d\u7684 \u023a\u023e", Nip44.decrypt("ArIJia3D3cQc0sQ1lSwNWakTFdjFIY1QQFc/w3SVQ6yvbG2S0x4Yu86QGwPTy7mP3961I1XqB6SFFTzqDZZavhxoWMj7mEVGMQIsh2RLWI5EYQaQDIePSnXPlzf7CIt+voTD", ck))
        }
        run {
            val ck = Nip44.conversationKey(bytes("875adb475056aec0b4809bd2db9aa00cff53a649e7b59d8edcbf4e6330b0995c"), bytes(NostrSign.pubkey("9c05781112d5b0a2a7148a222e50e0bd891d6b60c5483f03456e982185944aae")))
            assertEquals("3b15c977e20bfe4b8482991274635edd94f366595b1a3d2993515705ca3cedb8", hex(ck))
            assertEquals("Ao1EQnE+udR5EXXLBA2Y1vxb6IZNbsL4nPCJWisrctGxY3AduCS+jTUgAAnfvKafkmpy15+i9YMwCdccisRa8SvzW671T2JO4LFSPX31K4kYUKelSAdSPwe9NwO6LhOsnoJ+", Nip44.encrypt("pepper\ud83d\udc40\u0457\u0436\u0430\u043a", ck, bytes("8d4442713eb9d4791175cb040d98d6fc5be8864d6ec2f89cf0895a2b2b72d1b1")))
            assertEquals("pepper\ud83d\udc40\u0457\u0436\u0430\u043a", Nip44.decrypt("Ao1EQnE+udR5EXXLBA2Y1vxb6IZNbsL4nPCJWisrctGxY3AduCS+jTUgAAnfvKafkmpy15+i9YMwCdccisRa8SvzW671T2JO4LFSPX31K4kYUKelSAdSPwe9NwO6LhOsnoJ+", ck))
        }
        run {
            val ck = Nip44.conversationKey(bytes("eba1687cab6a3101bfc68fd70f214aa4cc059e9ec1b79fdb9ad0a0a4e259829f"), bytes(NostrSign.pubkey("dff20d262bef9dfd94666548f556393085e6ea421c8af86e9d333fa8747e94b3")))
            assertEquals("4f1538411098cf11c8af216836444787c462d47f97287f46cf7edb2c4915b8a5", hex(ck))
            assertEquals("AiGAtSrmRfz59QgNgbHwtdbyzXf/PJhogrtUkVhGLzQHv4qhKQwnFQ54OjVMgqCea/Vj0YqBSdhqNR777TJ4zIUk7R0fnizp6l1zwgzWv7+ee6u+0/89KIjY5q1wu6inyuiv", Nip44.encrypt("( \u0361\u00b0 \u035c\u0296 \u0361\u00b0)", ck, bytes("2180b52ae645fcf9f5080d81b1f0b5d6f2cd77ff3c986882bb549158462f3407")))
            assertEquals("( \u0361\u00b0 \u035c\u0296 \u0361\u00b0)", Nip44.decrypt("AiGAtSrmRfz59QgNgbHwtdbyzXf/PJhogrtUkVhGLzQHv4qhKQwnFQ54OjVMgqCea/Vj0YqBSdhqNR777TJ4zIUk7R0fnizp6l1zwgzWv7+ee6u+0/89KIjY5q1wu6inyuiv", ck))
        }
        run {
            val ck = Nip44.conversationKey(bytes("d5633530f5bcfebceb5584cfbbf718a30df0751b729dd9a789b9f30c0587d74e"), bytes(NostrSign.pubkey("b74e6a341fb134127272b795a08b59250e5fa45a82a2eb4095e4ce9ed5f5e214")))
            assertEquals("75fe686d21a035f0c7cd70da64ba307936e5ca0b20710496a6b6b5f573377bdd", hex(ck))
            assertEquals("AuTNX3zk7qAkvHGxetRWqYanSsQmwsYrChXrXFyPiItoIBsWu1CB+sStla2M4VeANASHxM78i1CfHQQH1YbBy24Tng7emYW44ol6QkFD6D8Zq7QPl+8L1c47lx8RoODEQMvNCbOk5ffUV3/AhONHBXnffrI+0025c+uRGzfqpYki4lBqm9iYU+k3Tvjczq9wU0mkVDEaM34WiQi30MfkJdRbeeYaq6kNvGPunLb3xdjjs5DL720d61Flc5ZfoZm+CBhADy9D9XiVZYLKAlkijALJur9dATYKci6OBOoc2SJS2Clai5hOVzR0yVeyHRgRfH9aLSlWW5dXcUxTo7qqRjNf8W5+J4jF4gNQp5f5d0YA4vPAzjBwSP/5bGzNDslKfcAH", Nip44.encrypt("\u0645\u064f\u0646\u064e\u0627\u0642\u064e\u0634\u064e\u0629\u064f \u0633\u064f\u0628\u064f\u0644\u0650 \u0627\u0650\u0633\u0652\u062a\u0650\u062e\u0652\u062f\u064e\u0627\u0645\u0650 \u0627\u0644\u0644\u064f\u0651\u063a\u064e\u0629\u0650 \u0641\u0650\u064a \u0627\u0644\u0646\u064f\u0651\u0638\u064f\u0645\u0650 \u0627\u0644\u0652\u0642\u064e\u0627\u0626\u0650\u0645\u064e\u0629\u0650 \u0648\u064e\u0641\u0650\u064a\u0645 \u064a\u064e\u062e\u064f\u0635\u064e\u0651 \u0627\u0644\u062a\u064e\u0651\u0637\u0652\u0628\u0650\u064a\u0642\u064e\u0627\u062a\u064f \u0627\u0644\u0652\u062d\u0627\u0633\u064f\u0648\u0628\u0650\u064a\u064e\u0651\u0629\u064f\u060c", ck, bytes("e4cd5f7ce4eea024bc71b17ad456a986a74ac426c2c62b0a15eb5c5c8f888b68")))
            assertEquals("\u0645\u064f\u0646\u064e\u0627\u0642\u064e\u0634\u064e\u0629\u064f \u0633\u064f\u0628\u064f\u0644\u0650 \u0627\u0650\u0633\u0652\u062a\u0650\u062e\u0652\u062f\u064e\u0627\u0645\u0650 \u0627\u0644\u0644\u064f\u0651\u063a\u064e\u0629\u0650 \u0641\u0650\u064a \u0627\u0644\u0646\u064f\u0651\u0638\u064f\u0645\u0650 \u0627\u0644\u0652\u0642\u064e\u0627\u0626\u0650\u0645\u064e\u0629\u0650 \u0648\u064e\u0641\u0650\u064a\u0645 \u064a\u064e\u062e\u064f\u0635\u064e\u0651 \u0627\u0644\u062a\u064e\u0651\u0637\u0652\u0628\u0650\u064a\u0642\u064e\u0627\u062a\u064f \u0627\u0644\u0652\u062d\u0627\u0633\u064f\u0648\u0628\u0650\u064a\u064e\u0651\u0629\u064f\u060c", Nip44.decrypt("AuTNX3zk7qAkvHGxetRWqYanSsQmwsYrChXrXFyPiItoIBsWu1CB+sStla2M4VeANASHxM78i1CfHQQH1YbBy24Tng7emYW44ol6QkFD6D8Zq7QPl+8L1c47lx8RoODEQMvNCbOk5ffUV3/AhONHBXnffrI+0025c+uRGzfqpYki4lBqm9iYU+k3Tvjczq9wU0mkVDEaM34WiQi30MfkJdRbeeYaq6kNvGPunLb3xdjjs5DL720d61Flc5ZfoZm+CBhADy9D9XiVZYLKAlkijALJur9dATYKci6OBOoc2SJS2Clai5hOVzR0yVeyHRgRfH9aLSlWW5dXcUxTo7qqRjNf8W5+J4jF4gNQp5f5d0YA4vPAzjBwSP/5bGzNDslKfcAH", ck))
        }
        run {
            val ck = Nip44.conversationKey(bytes("d5633530f5bcfebceb5584cfbbf718a30df0751b729dd9a789b9f30c0587d74e"), bytes(NostrSign.pubkey("b74e6a341fb134127272b795a08b59250e5fa45a82a2eb4095e4ce9ed5f5e214")))
            assertEquals("75fe686d21a035f0c7cd70da64ba307936e5ca0b20710496a6b6b5f573377bdd", hex(ck))
            assertEquals("AjjRygq++eX1ZOiXYahs7gRXS2gl0+8gY7EK11iZ5LAjbOTrlfrxak5Lki42v2jMPpLSicy8eHjsWkkMtF0i925vOaKG/ZkMHh9ccQBdfTvgEGKzztedqDCAWb5TP1YwU1PsWaiiqG3+WgVvJiO4lUdMHXL7+zKKx8bgDtowzz4QAwI=", Nip44.encrypt("\u0627\u0644\u0643\u0644 \u0641\u064a \u0627\u0644\u0645\u062c\u0645\u0648 \u0639\u0629 (5)", ck, bytes("38d1ca0abef9e5f564e89761a86cee04574b6825d3ef2063b10ad75899e4b023")))
            assertEquals("\u0627\u0644\u0643\u0644 \u0641\u064a \u0627\u0644\u0645\u062c\u0645\u0648 \u0639\u0629 (5)", Nip44.decrypt("AjjRygq++eX1ZOiXYahs7gRXS2gl0+8gY7EK11iZ5LAjbOTrlfrxak5Lki42v2jMPpLSicy8eHjsWkkMtF0i925vOaKG/ZkMHh9ccQBdfTvgEGKzztedqDCAWb5TP1YwU1PsWaiiqG3+WgVvJiO4lUdMHXL7+zKKx8bgDtowzz4QAwI=", ck))
        }
        run {
            val ck = Nip44.conversationKey(bytes("d5633530f5bcfebceb5584cfbbf718a30df0751b729dd9a789b9f30c0587d74e"), bytes(NostrSign.pubkey("b74e6a341fb134127272b795a08b59250e5fa45a82a2eb4095e4ce9ed5f5e214")))
            assertEquals("75fe686d21a035f0c7cd70da64ba307936e5ca0b20710496a6b6b5f573377bdd", hex(ck))
            assertEquals("Ak8aMZCfNIOp5pyFSaVbvJryX6W77Pe9MtmJb4PvLhLgh/TsxPLFSANcT67EC1t/qxjru5ZoADjKVEt2ejdx+xGvH49mcdfbc+l+L7gJtkH7GLKpE9pQNQWNHMAmj043PAXJZ++fiJObMRR2mye5VHEANzZWkZXMrXF7YjuG10S1pOU=", Nip44.encrypt("\ud835\udd91\ud835\udd86\ud835\udd9f\ud835\udd9e \u793e\u6703\u79d1\u5b78\u9662\u8a9e\u5b78\u7814\u7a76\u6240", ck, bytes("4f1a31909f3483a9e69c8549a55bbc9af25fa5bbecf7bd32d9896f83ef2e12e0")))
            assertEquals("\ud835\udd91\ud835\udd86\ud835\udd9f\ud835\udd9e \u793e\u6703\u79d1\u5b78\u9662\u8a9e\u5b78\u7814\u7a76\u6240", Nip44.decrypt("Ak8aMZCfNIOp5pyFSaVbvJryX6W77Pe9MtmJb4PvLhLgh/TsxPLFSANcT67EC1t/qxjru5ZoADjKVEt2ejdx+xGvH49mcdfbc+l+L7gJtkH7GLKpE9pQNQWNHMAmj043PAXJZ++fiJObMRR2mye5VHEANzZWkZXMrXF7YjuG10S1pOU=", ck))
        }
        run {
            val ck = Nip44.conversationKey(bytes("d5633530f5bcfebceb5584cfbbf718a30df0751b729dd9a789b9f30c0587d74e"), bytes(NostrSign.pubkey("b74e6a341fb134127272b795a08b59250e5fa45a82a2eb4095e4ce9ed5f5e214")))
            assertEquals("75fe686d21a035f0c7cd70da64ba307936e5ca0b20710496a6b6b5f573377bdd", hex(ck))
            assertEquals("AqPiGSQthUZecK3NZAtWSz/v9X0u+HRdXnoGY7LczOtUf05aMF89q1FLwJvaFJYICZoMYgRJHFLwPiOHce7fuAc40kX0wXJvipyBJ9HzCOj7CgtnC1/cmPCHR3s5AIORmroBWglm1LiFMohv1FSPEbaBD51VXxJa4JyWpYhreSOEjn1wd0lMKC9b+osV2N2tpbs+rbpQem2tRen3sWflmCqjkG5VOVwRErCuXuPb5+hYwd8BoZbfCrsiAVLd7YT44dRtKNBx6rkabWfddKSLtreHLDysOhQUVOp/XkE7OzSkWl6sky0Hva6qJJ/V726hMlomvcLHjE41iKmW2CpcZfOedg==", Nip44.encrypt("\ud83d\ude48 \ud83d\ude49 \ud83d\ude4a 0\ufe0f\u20e3 1\ufe0f\u20e3 2\ufe0f\u20e3 3\ufe0f\u20e3 4\ufe0f\u20e3 5\ufe0f\u20e3 6\ufe0f\u20e3 7\ufe0f\u20e3 8\ufe0f\u20e3 9\ufe0f\u20e3 \ud83d\udd1f Power\u0644\u064f\u0644\u064f\u0635\u0651\u0628\u064f\u0644\u064f\u0644\u0635\u0651\u0628\u064f\u0631\u0631\u064b \u0963 \u0963h \u0963 \u0963\u5197", ck, bytes("a3e219242d85465e70adcd640b564b3feff57d2ef8745d5e7a0663b2dccceb54")))
            assertEquals("\ud83d\ude48 \ud83d\ude49 \ud83d\ude4a 0\ufe0f\u20e3 1\ufe0f\u20e3 2\ufe0f\u20e3 3\ufe0f\u20e3 4\ufe0f\u20e3 5\ufe0f\u20e3 6\ufe0f\u20e3 7\ufe0f\u20e3 8\ufe0f\u20e3 9\ufe0f\u20e3 \ud83d\udd1f Power\u0644\u064f\u0644\u064f\u0635\u0651\u0628\u064f\u0644\u064f\u0644\u0635\u0651\u0628\u064f\u0631\u0631\u064b \u0963 \u0963h \u0963 \u0963\u5197", Nip44.decrypt("AqPiGSQthUZecK3NZAtWSz/v9X0u+HRdXnoGY7LczOtUf05aMF89q1FLwJvaFJYICZoMYgRJHFLwPiOHce7fuAc40kX0wXJvipyBJ9HzCOj7CgtnC1/cmPCHR3s5AIORmroBWglm1LiFMohv1FSPEbaBD51VXxJa4JyWpYhreSOEjn1wd0lMKC9b+osV2N2tpbs+rbpQem2tRen3sWflmCqjkG5VOVwRErCuXuPb5+hYwd8BoZbfCrsiAVLd7YT44dRtKNBx6rkabWfddKSLtreHLDysOhQUVOp/XkE7OzSkWl6sky0Hva6qJJ/V726hMlomvcLHjE41iKmW2CpcZfOedg==", ck))
        }
    }
}
