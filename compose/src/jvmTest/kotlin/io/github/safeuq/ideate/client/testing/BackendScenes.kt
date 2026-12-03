package io.github.safeuq.ideate.client.testing

import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.ide.model.RdCodeWithMeProject
import com.jetbrains.rd.ide.model.RdOpenSolution
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.Solution
import com.jetbrains.rd.ide.model.solutionModel

/**
 * What the backend does, one function per step a test needs; added only when a test needs one
 * (docs/plans/protocol-replay-tests.md). Each runs on the backend's scheduler, inside
 * [FakeBackend.backend].
 */

/** Opens a project at [hostPath], e.g. "/work/alpha", as the solution under [key]. */
internal fun IProtocol.addSolution(key: Int, hostPath: String): Solution {
  val name = hostPath.trimEnd('/').substringAfterLast('/')
  val solution =
    Solution(
      RdProjectId("p-$name"),
      RdOpenSolution(
        RdCodeWithMeProject(name, "user", "kernel-$name", hostPath, hostPath),
        false,
      ),
      emptyList(),
    )
  solutionModel.solutions[key] = solution
  return solution
}
