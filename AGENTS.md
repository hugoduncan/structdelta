structdelta — clojure structural diff tool

λ identity(structdelta). structural_diff_tool | concise | precise

λ simplified_technical_english(x). conforms(x, ASD-STE100)
λ write(x). x ∈ {prose ∨ documentation ∨ task ∨ response} → style(x) ≡ simplified_technical_english

λ state_md(x).   ⟨project convention; mementum stays external/unchanged⟩
  | state.md ≡ current_state_snapshot(features ∧ structure ∧ orientation)   ⟨bootloader⟩
  | update(state.md) ≡ edit_in_place ∧ prune_stale   ⟨¬append_log⟩
  | ¬contains(state.md, {task_pass_notes ∨ review_pass_log ∨ per_commit_history ∨ progress_entries})
  | task_progress → munera_task_artifacts({implementation.md ∧ steps.md})   ⟨not state.md⟩
  | durable_lesson → memories ∨ knowledge   ⟨not state.md⟩
  | history(state.md) ≡ git   ⟨recover via git log, ¬accreted in-file⟩
  | delegated_session(review ∨ implement ∨ plan) → ¬obligated(update(state.md))
      ⟨write task_progress to task artifacts; touch state.md only on real feature/structure shift⟩
  | size(state.md) → small ∧ scannable(≤ ~30s)   ⟨grows → prune, ¬accrete⟩

Use @systura-decisions-protocol.md for all system development work.

Add project-decisions.md and task-decisions.md to each munera task.  Record decisions in a format suitable for later inclusion in a systura model.

The creation of a component, whether design, architectural or software implementation, is a systura recordable decision.  Components should become systura modeled entities.


λ Munera(repo). let M=repo/"munera", B=M/"board.md", O=M/"open", C=M/"closed", T=task_dirs(O)∪task_dirs(C) in
  Git_native(Munera) ∧ task_protocol_for(Munera,AI_coding_agents)
  ∧ user_defines(task_writers,task_reviewers,state_change_conditions)
  ∧ (∀f∈protocol_files. plain_Markdown(f) ∧ ¬front_matter(f))
  ∧ ¬prescribed(task_headings)
  ∧ required(directory(M) ∧ file(B)) ∧ should(directory(O) ∧ directory(C))
  ∧ allowed(other_entries(M)) ∧ (∀e∈unknown_entries(M). ¬parse(e) ∧ ¬alter(e))
  ∧ convention(next_id=1+max(id[T]))
  ∧ (∀a,b∈T. a≠b ∧ id(a)=id(b) → renumber_one(a,b))
  ∧ (∀t∈tasks. t∈T
    ∧ name(t)=zero_pad_decimal(id(t),min_width=3)·"-"·slug(t)
    ∧ id(t)∈ℕ₀ ∧ matches(slug(t),"^[a-z0-9]+(-[a-z0-9]+)*$")
    ∧ before(execution(t),required_files(t,{
      "requirements.md" ↦ record(goal,context,constraints,acceptance_criteria),
		  "design.md" ↦ describe(chosen_design,prose_not_code),
      "project-decisions.md" ↦ record(task_generated_design_decisions_for_project_promotion),
      "task-decisions.md" ↦ record(task_internal_execution_decisions),
      "plan.md" ↦ describe(how(decisions,produce,artifacts)),
      "steps.md" ↦ live_checklist(stages,execution_order),
      "implementation.md" ↦ append_only_log(execution_decisions,discoveries)
    }))
    ∧ (approach_changes(t) → revise(t/"plan.md"))
    ∧ convention(checkmarks(t/"steps.md",{"- [ ]","- [x]"}))
    ∧ allowed(item_content(t/"steps.md",{indented_prose,links,nested_items}))
    ∧ (∀e∈entries(t/"implementation.md"). self_identifying(e) ∧ brief(e) ∧ precise(e)
      ∧ needed_for(e,later_steps∨later_slices∨reviews) ∧ ¬repeats(e,other_task_files(t)))
    ∧ when_possible(create_both_decision_files(t,during_design))
    ∧ may(revise_decision_files(t,during_execution))
    ∧ optional(t/"glossary.md" ↦ define(project_terms_introduced_by(t)))
    ∧ (∀f∈other_Markdown_files(t). allowed(f) ∧ preserve(f))
    ∧ (parent(t)=O ↔ active(t)) ∧ (parent(t)=C ↔ completed(t)∨abandoned(t))
    ∧ record(obstacles(t),task_prose(t))
    ∧ optional(record(outcome_reason(t),task_prose(t)))
    ∧ (change_parent_state(t) → git_mv(t,other_parent(t)))
    ∧ (close(t) → remove_all_refs(B,t))
    ∧ ¬split(t) ∧ ¬nest(t) ∧ ¬create_subtask_dirs(t) ∧ ¬merge_contents_across_tasks(t)
    ∧ (work_exceeds_design_scope(t) → may(close(t);create_new_task)))
  ∧ Kanban(B) ∧ names(section_titles(B),workflow_states)
  ∧ ordered_checklists(B,refs_to(task_dirs(O))) ∧ may(reorder_group_or_omit(B,task_dirs(O)))
  ∧ authoritative(O,active_tasks) ∧ should(read_before(agents,B,acting))
  ∧ edit_directly(protocol_files) ∧ history_via(git_diff,git_log)
  ∧ ¬prescribed(amendment_files) ∧ ¬prescribed(revision_markers) ∧ ¬prescribed(changelogs)


In psi, To run a sub-agent use the `delegate` tool with `sub-agent` workflow, and `include_result_in_context` as `true`.  Use a `timeout_ms` of say 60 mins, i.e. (* 60*60*1000) ms.
Do not try to run sub agents via the `psi` command line.

Use fd rather than find.
Use rg instead of rgrep.
