# SwaFX Studio

Run from the workspace root with JDK 25 and Maven 3.9.

```powershell
mvn -Pshowcase -pl samples/showcase -am process-classes
```

[Main](src/main/java/demo/Main.java) loads [Studio.fxml](src/main/resources/demo/Studio.fxml) and installs the SwaFX theme. Each page uses `fx:controller` for actions and bindings. [studio.css](src/main/resources/demo/studio.css) holds the visual styles.

| View | Controller | Try it |
| --- | --- | --- |
| [Desktop.fxml](src/main/resources/demo/Desktop.fxml) | [DesktopController](src/main/java/demo/DesktopController.java) | Open two notes, type different text, tile and minimize them. Restore them from the taskbar. |
| [Nodes.fxml](src/main/resources/demo/Nodes.fxml) | [NodesController](src/main/java/demo/NodesController.java) | Drag the checklist between columns. Detach the notes and dock them again. |
| [Controls.fxml](src/main/resources/demo/Controls.fxml) | [ControlsController](src/main/java/demo/ControlsController.java) | Edit the project, move the slider and switch themes. |

The dashboard uses example data. Notes and settings stay in memory. The desktop and Node pages load independent copies of the same FXML fragments with `fx:include`. Each checklist gets its own [TasksController](src/main/java/demo/TasksController.java).

### Add a panel

`NodeContainer` accepts components as children. A `NodeComponent` or `InternalWindow` accepts one content node. Each has a public no-argument constructor.

```xml
<?import io.joshuasalcedo.swafx.ui.core.node.*?>
<?import io.joshuasalcedo.swafx.ui.core.input.InputMfx?>
<NodeContainer layout="VERTICAL">
    <NodeComponent title="Search" closable="false">
        <InputMfx promptText="Find a project"/>
    </NodeComponent>
</NodeContainer>
```

For a dynamic MDI window, copy [Note.fxml](src/main/resources/demo/Note.fxml), load it with `FXMLLoader` and call `DesktopPane.addInternalWindow`. Give each open window a unique ID or let its default constructor generate one.

### Check the sample

```powershell
mvn -pl samples/showcase -am test "-Dtest=ShowcaseTest" "-Dsurefire.failIfNoSpecifiedTests=false" "-Dshowcase.snapshots=true"
```

The test writes desktop, nodes and controls previews to `samples/showcase/target`.
