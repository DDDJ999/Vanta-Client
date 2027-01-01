package baritone.api.behavior;
public interface IPathingBehavior { Object getGoal(); boolean isPathing(); java.util.Optional<baritone.api.pathing.calc.IPath> getPath(); }