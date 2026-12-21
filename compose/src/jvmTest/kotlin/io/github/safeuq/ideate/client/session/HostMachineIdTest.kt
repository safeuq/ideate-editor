package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.HostIdeInfo
import com.jetbrains.rd.ide.model.RdEelOsFamily
import com.jetbrains.rd.ide.model.hostInfoModel
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.reactive.whenTrue
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The backend machine's id, which names the folders stored terminal tabs keep. */
class HostMachineIdTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The id is there at the first read, made off the rd thread as a restored tab's start makes it.
   * `hostInfoModel` is an rd extension made on first access, and this backend sends the id once the
   * client's model exists (`connected`). Made only at that read, the model was still empty, and a
   * restored tab lost its folder; the next tab, a moment later, had it.
   */
  @Test
  fun theMachineIdIsThereAtTheFirstRead() {
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      val model = protocol.hostInfoModel
      model.connected.whenTrue(Lifetime.Eternal) {
        model.hostIdeInfo.set(
          HostIdeInfo(
            productCode = "IU",
            licenseMetadata = null,
            osName = "Mac OS X",
            osVersion = "27.2",
            rdMachineId = "23888a6f-a97e-4246-b9a9-20a835ed6667",
            eelOsFamily = RdEelOsFamily.Posix,
          ),
        )
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    assertEquals("23888a6f-a97e-4246-b9a9-20a835ed6667", session.rdMachineId)
  }
}
