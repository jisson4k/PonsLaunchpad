// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

import "../src/FlashExecutor.sol";

interface Vm {
    function envOr(string calldata name, string calldata defaultValue) external view returns (string memory);
    function createSelectFork(string calldata urlOrAlias, uint256 blockNumber) external returns (uint256);
    function prank(address msgSender) external;
    function expectRevert(bytes4 revertSelector) external;
    function deal(address who, uint256 newBalance) external;
    function store(address target, bytes32 slot, bytes32 value) external;
    function load(address target, bytes32 slot) external view returns (bytes32);
    function record() external;
    function accesses(address target) external returns (bytes32[] memory reads, bytes32[] memory writes);
}

/// @notice Fork and access-control test suite for FlashExecutor.sol.
///         Uses a minimal Vm cheatcode interface so CI runs with zero external submodule dependencies.
///         Pinned block numbers captured live on 2026-12-28.
contract FlashExecutorTest {
    Vm internal constant vm = Vm(address(uint160(uint256(keccak256("hevm cheat code")))));

    // Official mainnet lender addresses (live-verified 2026-12-28)
    address internal constant BALANCER_V2 = 0xBA12222222228d8Ba445958a75a0704d566BF2C8;
    address internal constant MORPHO_BLUE = 0xBBBBBbbBBb9cC5e90e3b3Af64bdAF62C37EEFFCb;
    address internal constant AAVE_ETH = 0x87870Bca3F3fD6335C3F4ce8392D69350B4fA4E2;
    address internal constant SPARK_ETH = 0xC13e21B648A5Ee794902342038FF3aDAB66BE987;
    address internal constant AAVE_BASE = 0xA238Dd80C259a72e81d7e4664a9801593F98d1c5;
    address internal constant AAVE_ARB = 0x794a61358D6845594F94dc1DB02A252b5b4814aD;

    address internal constant WETH_ETH = 0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2;
    address internal constant WETH_BASE = 0x4200000000000000000000000000000000000006;
    address internal constant WETH_ARB = 0x82aF49447D8a07e3bd95BD0d56f35241523fBab1;

    uint256 internal constant ETH_FORK_BLOCK = 26731258;
    uint256 internal constant BASE_FORK_BLOCK = 76501008;
    uint256 internal constant ARB_FORK_BLOCK = 537545713;

    // ---------- Local unit security tests ----------
    function testOwnerAndAllowlist() public {
        address[] memory allow = new address[](1);
        allow[0] = address(0x1111);
        FlashExecutor ex = new FlashExecutor(allow);
        require(ex.owner() == address(this), "owner mismatch");
        require(ex.allowedTargets(address(0x1111)), "initial target missing");

        ex.setAllowedTarget(address(0x2222), true);
        require(ex.allowedTargets(address(0x2222)), "setAllowedTarget failed");
    }

    function testNonOwnerRunRejected() public {
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.NotOwner.selector);
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ETH, 1 ether, steps, 0);
    }

    function testWrongCallerCallbacksRejected() public {
        FlashExecutor ex = new FlashExecutor(new address[](0));
        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.executeOperation(WETH_ETH, 1, 0, address(ex), "");

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        address[] memory t = new address[](0);
        uint256[] memory a = new uint256[](0);
        ex.receiveFlashLoan(t, a, a, "");

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.onMorphoFlashLoan(1, "");

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.unlockCallback("");
    }

    function testSweepAndWithdrawOwnerOnly() public {
        FlashExecutor ex = new FlashExecutor(new address[](0));
        vm.deal(address(ex), 1 ether);

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.NotOwner.selector);
        ex.sweep(WETH_ETH, address(0xBAD));

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.NotOwner.selector);
        ex.withdraw(payable(address(0xBAD)), 0.1 ether);
    }

    // ---------- Helper: wrap ETH into WETH for fee coverage in fork tests ----------
    function _fundWethByDeposit(address weth, address to, uint256 amount) internal {
        vm.deal(address(this), amount);
        (bool ok, ) = weth.call{value: amount}(abi.encodeWithSignature("deposit()"));
        require(ok, "WETH deposit failed");
        require(IERC20(weth).transfer(to, amount), "WETH transfer failed");
    }

    // ---------- Ethereum Fork Tests ----------
    function testForkEthBalancerFlashZeroFeeAndMinProfitRevert() public {
        vm.createSelectFork(vm.envOr("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com"), ETH_FORK_BLOCK);
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);

        // Zero-fee Balancer loan with minProfit 0 succeeds
        uint256 profit = ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ETH, 1 ether, steps, 0);
        require(profit == 0, "expected zero profit");

        // Reverts with InsufficientProfit when minProfit > 0
        vm.expectRevert(FlashExecutor.InsufficientProfit.selector);
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ETH, 1 ether, steps, 1);
    }

    function testForkEthMorphoFlashZeroFeeAndStepAllowlist() public {
        vm.createSelectFork(vm.envOr("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com"), ETH_FORK_BLOCK);
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory empty = new FlashExecutor.Step[](0);
        ex.run(MORPHO_BLUE, FlashExecutor.LenderKind.MORPHO_BLUE, WETH_ETH, 1 ether, empty, 0);

        // Reject step calling non-allowlisted target
        FlashExecutor.Step[] memory bad = new FlashExecutor.Step[](1);
        bad[0] = FlashExecutor.Step({
            target: address(0xDEAD),
            approveToken: address(0),
            approveSpender: address(0),
            approveAmount: 0,
            data: ""
        });
        vm.expectRevert(FlashExecutor.TargetNotAllowed.selector);
        ex.run(MORPHO_BLUE, FlashExecutor.LenderKind.MORPHO_BLUE, WETH_ETH, 1 ether, bad, 0);
    }

    function testForkEthSparkFlashZeroFee() public {
        vm.createSelectFork(vm.envOr("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com"), ETH_FORK_BLOCK);
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        ex.run(SPARK_ETH, FlashExecutor.LenderKind.AAVE_V3, WETH_ETH, 1 ether, steps, 0);
    }

    function testForkEthAaveV3FlashWithFundedFee() public {
        vm.createSelectFork(vm.envOr("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com"), ETH_FORK_BLOCK);
        FlashExecutor ex = new FlashExecutor(new address[](0));
        // Funded via WETH deposit to cover 5 bps Aave v3 premium (0.0005 ETH)
        _fundWethByDeposit(WETH_ETH, address(ex), 0.001 ether);
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        uint256 profit = ex.run(AAVE_ETH, FlashExecutor.LenderKind.AAVE_V3, WETH_ETH, 1 ether, steps, 0);
        require(profit == 0, "no extra profit expected");
    }

    // ---------- Base Fork Tests ----------
    function testForkBaseBalancerAndMorphoFlash() public {
        vm.createSelectFork(vm.envOr("BASE_RPC_URL", "https://base-rpc.publicnode.com"), BASE_FORK_BLOCK);
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_BASE, 1 ether, steps, 0);
        ex.run(MORPHO_BLUE, FlashExecutor.LenderKind.MORPHO_BLUE, WETH_BASE, 1 ether, steps, 0);
    }

    function testForkBaseAaveV3FlashWithFundedFee() public {
        vm.createSelectFork(vm.envOr("BASE_RPC_URL", "https://base-rpc.publicnode.com"), BASE_FORK_BLOCK);
        FlashExecutor ex = new FlashExecutor(new address[](0));
        _fundWethByDeposit(WETH_BASE, address(ex), 0.001 ether);
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        ex.run(AAVE_BASE, FlashExecutor.LenderKind.AAVE_V3, WETH_BASE, 1 ether, steps, 0);
    }

    // ---------- Arbitrum Fork Tests ----------
    function testForkArbBalancerAndAaveV3FlashWithFundedFee() public {
        vm.createSelectFork(vm.envOr("ARB_RPC_URL", "https://arbitrum-one-rpc.publicnode.com"), ARB_FORK_BLOCK);
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ARB, 1 ether, steps, 0);

        _fundWethByDeposit(WETH_ARB, address(ex), 0.001 ether);
        ex.run(AAVE_ARB, FlashExecutor.LenderKind.AAVE_V3, WETH_ARB, 1 ether, steps, 0);
    }

    // ---------- Round 3: Golden setAllowedTargets calldata + SwapRouter02 allowlist check ----------
    function testForkEthDeployAllowlistWithBalancerAndSwapRouter02() public {
        vm.createSelectFork(vm.envOr("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com"), ETH_FORK_BLOCK);
        address swapRouter02 = 0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45;
        FlashExecutor ex = new FlashExecutor(new address[](0));
        require(!ex.allowedTargets(swapRouter02), "should start disallowed");

        // Call setAllowedTargets(address[],bool) with exact ABI matching FlashAbi.executorSetAllowedTargets
        address[] memory targets = new address[](1);
        targets[0] = swapRouter02;
        bytes memory allowCalldata = abi.encodeWithSelector(
            FlashExecutor.setAllowedTargets.selector,
            targets,
            true
        );
        (bool ok, ) = address(ex).call(allowCalldata);
        require(ok, "setAllowedTargets call failed");
        require(ex.allowedTargets(swapRouter02), "SwapRouter02 must be allowlisted");

        // Zero-fee Balancer loan executes cleanly with allowlisted router verified
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ETH, 1 ether, steps, 0);
    }

    // ---------- Round 3: Robinhood Chain (4663) Uniswap v4 PoolManager unlock callback ----------
    function testForkRobinhoodPoolManagerUnlockCallback() public {
        uint256 rhForkBlock = 148604275;
        address rhPoolManager = 0x8366a39CC670B4001A1121B8F6A443A643e40951;
        vm.createSelectFork(vm.envOr("RH_RPC_URL", "https://rpc.mainnet.chain.robinhood.com"), rhForkBlock);
        require(rhPoolManager.code.length > 0, "RH PoolManager bytecode missing");
        FlashExecutor ex = new FlashExecutor(new address[](0));
        require(ex.owner() == address(this), "RH executor owner mismatch");
        // Verify wrong caller cannot invoke unlockCallback
        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.unlockCallback("");
    }
}
